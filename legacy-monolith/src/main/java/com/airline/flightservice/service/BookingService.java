package com.airline.flightservice.service;

import com.airline.flightservice.dto.booking.BookingRequest;
import com.airline.flightservice.dto.booking.BookingResponse;
import com.airline.flightservice.dto.booking.BookingResult;

import com.airline.flightservice.entity.Booking;
import com.airline.flightservice.entity.BookingStatus;
import com.airline.flightservice.entity.Flight;
import com.airline.flightservice.entity.User;

import com.airline.flightservice.exception.FlightNotFoundException;

import com.airline.flightservice.repository.BookingRepository;
import com.airline.flightservice.repository.FlightRepository;
import com.airline.flightservice.repository.UserRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class BookingService {

    private final BookingRepository bookingRepository;
    private final FlightRepository flightRepository;
    private final UserRepository userRepository;

    // ==========================================
    // CREATE BOOKING
    // ==========================================

    @Transactional
    public BookingResult createBooking(
            Long userId,
            BookingRequest request,
            String idempotencyKey
    ) {

        validateRequest(request);

        validateIdempotencyKey(idempotencyKey);

        // Lock user before checking idempotency.
        User user = lockActiveUser(userId);

        Optional<Booking> existingBooking =
                bookingRepository
                        .findByUser_IdAndIdempotencyKey(
                                userId,
                                idempotencyKey
                        );

        if (existingBooking.isPresent()) {

            Booking existing = existingBooking.get();

            validateIdempotentRequest(
                    existing,
                    request
            );

            return new BookingResult(
                    toResponse(existing),
                    false
            );
        }

        // Lock flight before checking inventory.
        Flight flight = flightRepository
                .findByIdForUpdate(request.flightId())
                .orElseThrow(
                        () -> new FlightNotFoundException(
                                request.flightId()
                        )
                );

        validateFlightDeparture(flight);

        int requestedSeats = request.seatCount();

        if (flight.getAvailableSeats() < requestedSeats) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Insufficient available seats"
            );
        }

        BigDecimal unitPrice = flight.getPrice();

        BigDecimal totalPrice = unitPrice.multiply(
                BigDecimal.valueOf(requestedSeats)
        );

        // Managed entity: Hibernate dirty checking.
        flight.setAvailableSeats(
                flight.getAvailableSeats() - requestedSeats
        );

        Booking booking = Booking.builder()
                .user(user)
                .flight(flight)
                .seatCount(requestedSeats)
                .unitPrice(unitPrice)
                .totalPrice(totalPrice)
                .status(BookingStatus.CONFIRMED)
                .idempotencyKey(idempotencyKey)
                .build();

        Booking savedBooking =
                bookingRepository.saveAndFlush(booking);

        return new BookingResult(
                toResponse(savedBooking),
                true
        );
    }

    // ==========================================
    // GET USER BOOKINGS
    // ==========================================

    @Transactional(readOnly = true)
    public Page<BookingResponse> getUserBookings(
            Long userId,
            Pageable pageable
    ) {

        requireActiveUser(userId);

        return bookingRepository
                .findByUser_Id(userId, pageable)
                .map(this::toResponse);
    }

    // ==========================================
    // GET SINGLE BOOKING
    // ==========================================

    @Transactional(readOnly = true)
    public BookingResponse getBooking(
            Long userId,
            Long bookingId
    ) {

        requireActiveUser(userId);

        Booking booking = bookingRepository
                .findByIdAndUser_Id(bookingId, userId)
                .orElseThrow(this::bookingNotFound);

        return toResponse(booking);
    }

    // ==========================================
    // CANCEL BOOKING
    // ==========================================

    @Transactional
    public BookingResponse cancelBooking(
            Long userId,
            Long bookingId
    ) {

        // Same lock ordering as booking creation.
        lockActiveUser(userId);

        Booking booking = bookingRepository
                .findByIdAndUserIdForUpdate(
                        bookingId,
                        userId
                )
                .orElseThrow(this::bookingNotFound);

        // Cancellation is idempotent.
        if (booking.getStatus()
                == BookingStatus.CANCELLED) {

            return toResponse(booking);
        }

        Long flightId = booking.getFlight().getId();

        Flight flight = flightRepository
                .findByIdForUpdate(flightId)
                .orElseThrow(
                        () -> new FlightNotFoundException(
                                flightId
                        )
                );

        validateFlightDeparture(flight);

        long restoredSeats =
                (long) flight.getAvailableSeats()
                        + booking.getSeatCount();

        if (restoredSeats > flight.getTotalSeats()) {

            throw new IllegalStateException(
                    "Flight inventory invariant violated"
            );
        }

        flight.setAvailableSeats((int) restoredSeats);

        booking.setStatus(BookingStatus.CANCELLED);

        booking.setCancelledAt(Instant.now());

        // Both booking and flight are managed entities.
        bookingRepository.flush();

        return toResponse(booking);
    }

    // ==========================================
    // ADMIN: GET ALL BOOKINGS
    // ==========================================

    @Transactional(readOnly = true)
    public Page<BookingResponse> getAllBookings(
            Pageable pageable
    ) {

        return bookingRepository
                .findAll(pageable)
                .map(this::toResponse);
    }

    // ==========================================
    // PRIVATE HELPERS
    // ==========================================

    private User lockActiveUser(Long userId) {

        User user = userRepository
                .findByIdForUpdate(userId)
                .orElseThrow(this::inactiveAccount);

        if (!user.isEnabled()) {
            throw inactiveAccount();
        }

        return user;
    }

    private void requireActiveUser(Long userId) {

        User user = userRepository
                .findById(userId)
                .orElseThrow(this::inactiveAccount);

        if (!user.isEnabled()) {
            throw inactiveAccount();
        }
    }

    private void validateFlightDeparture(Flight flight) {

        if (!flight.getDeparture()
                .isAfter(LocalDateTime.now())) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Flight has already departed"
            );
        }
    }

    private void validateRequest(BookingRequest request) {

        if (request == null
                || request.flightId() == null
                || request.flightId() <= 0
                || request.seatCount() == null
                || request.seatCount() <= 0
                || request.seatCount() > 9) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid booking request"
            );
        }
    }

    private void validateIdempotencyKey(String key) {

        if (key == null
                || !key.matches("[A-Za-z0-9_-]{1,100}")) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid Idempotency-Key"
            );
        }
    }

    private void validateIdempotentRequest(
            Booking existing,
            BookingRequest request
    ) {

        boolean sameFlight =
                existing.getFlight().getId()
                        .equals(request.flightId());

        boolean sameSeatCount =
                existing.getSeatCount()
                        .equals(request.seatCount());

        if (!sameFlight || !sameSeatCount) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Idempotency key already used "
                            + "with a different request"
            );
        }
    }

    private ResponseStatusException bookingNotFound() {

        return new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Booking not found"
        );
    }

    private ResponseStatusException inactiveAccount() {

        return new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "User account is unavailable"
        );
    }

    private BookingResponse toResponse(Booking booking) {

        return new BookingResponse(

                booking.getId(),

                booking.getUser().getId(),

                booking.getFlight().getId(),

                booking.getFlight().getFlightNumber(),

                booking.getSeatCount(),

                booking.getUnitPrice(),

                booking.getTotalPrice(),

                booking.getStatus(),

                booking.getCreatedAt(),

                booking.getCancelledAt()
        );
    }
}