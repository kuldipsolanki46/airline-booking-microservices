package com.airline.flightservice.service;

import com.airline.flightservice.dto.SeatReservationRequest;
import com.airline.flightservice.dto.SeatReservationResponse;

import com.airline.flightservice.entity.Flight;
import com.airline.flightservice.entity.SeatReservation;
import com.airline.flightservice.entity.ReservationStatus;

import com.airline.flightservice.exception.FlightNotFoundException;

import com.airline.flightservice.repository.FlightRepository;
import com.airline.flightservice.repository.SeatReservationRepository;
import com.airline.flightservice.cache.FlightCache;

import lombok.RequiredArgsConstructor;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class SeatReservationService {
    private final FlightCache flightCache;
    private final FlightRepository flightRepository;

    private final SeatReservationRepository reservationRepository;

    // ==========================
    // Reserve Seats
    // ==========================

    @Transactional
    public SeatReservationResponse reserveSeats(
            Long flightId,
            UUID bookingId,
            SeatReservationRequest request) {

        if (request.seatCount() == null
                || request.seatCount() <= 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Seat count must be positive"
            );
        }

        // Lock the flight row for this transaction.

        Flight flight = flightRepository
                .findByIdForUpdate(flightId)
                .orElseThrow(
                        () -> new FlightNotFoundException(flightId)
                );

        // Check whether this booking was already processed.

        Optional<SeatReservation> existingReservation =
                reservationRepository.findByBookingId(bookingId);

        if (existingReservation.isPresent()) {

            SeatReservation reservation =
                    existingReservation.get();

            if (reservation.getStatus()
                    == ReservationStatus.RELEASED) {

                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Reservation has already been released"
                );
            }

            validateExistingReservation(
                    reservation,
                    flightId,
                    request.seatCount()
            );

            // Idempotent retry: don't deduct seats again.

            return toResponse(reservation);
        }

        // Prevent new reservations for departed flights.

        if (!flight.getDeparture().isAfter(LocalDateTime.now())) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Flight has already departed"
            );
        }

        if (flight.getAvailableSeats() < request.seatCount()) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Insufficient available seats"
            );
        }

        // Deduct inventory.

        flight.setAvailableSeats(
                flight.getAvailableSeats()
                        - request.seatCount()
        );

        // Store a durable reservation and price snapshot.

        SeatReservation reservation =
                SeatReservation.builder()

                        .bookingId(bookingId)
                        .flightId(flightId)
                        .seatCount(request.seatCount())
                        .unitPrice(flight.getPrice())
                        .status(ReservationStatus.RESERVED)
                        .createdAt(Instant.now())

                        .build();

        try {

            SeatReservation savedReservation =
                    reservationRepository.saveAndFlush(reservation);

            flightCache.evictAfterCommit(flightId);

            return toResponse(savedReservation);

        } catch (DataIntegrityViolationException exception) {

            // A booking ID might be submitted concurrently
            // against two different flights.

            if (exception.getCause() instanceof
                    org.hibernate.exception.ConstraintViolationException c
                    && "uk_seat_reservations_booking_id"
                    .equals(c.getConstraintName())) {

                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Booking ID is already associated with a reservation"
                );
            }

            throw exception;
        }
    }

    // ==========================
    // Release Seats
    // ==========================

    @Transactional
    public SeatReservationResponse releaseSeats(
            Long flightId,
            UUID bookingId) {

        Flight flight = flightRepository
                .findByIdForUpdate(flightId)
                .orElseThrow(
                        () -> new FlightNotFoundException(flightId)
                );

        Optional<SeatReservation> existingReservation =
                reservationRepository.findByBookingId(bookingId);

// No reservation exists yet.
// Create a cancellation marker to prevent future reservations.
        if (existingReservation.isEmpty()) {

            Instant now = Instant.now();

            SeatReservation cancellationMarker =
                    SeatReservation.builder()
                            .bookingId(bookingId)
                            .flightId(flightId)
                            .seatCount(0)
                            .unitPrice(BigDecimal.ZERO)
                            .status(ReservationStatus.RELEASED)
                            .createdAt(now)
                            .releasedAt(now)
                            .build();

            try {
                return toResponse(
                        reservationRepository.saveAndFlush(
                                cancellationMarker
                        )
                );
            } catch (DataIntegrityViolationException exception) {

                if (exception.getCause() instanceof
                        org.hibernate.exception.ConstraintViolationException c
                        && "uk_seat_reservations_booking_id"
                        .equals(c.getConstraintName())) {

                    throw new ResponseStatusException(
                            HttpStatus.CONFLICT,
                            "Booking ID is already associated with a reservation"
                    );
                }

                throw exception;
            }
        }

        SeatReservation reservation = existingReservation.get();

        if (!reservation.getFlightId().equals(flightId)) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Booking belongs to another flight"
            );
        }

        // Idempotent release.

        if (reservation.getStatus()
                == ReservationStatus.RELEASED) {

            return toResponse(reservation);
        }

        int restoredSeats =
                flight.getAvailableSeats()
                        + reservation.getSeatCount();

        if (restoredSeats > flight.getTotalSeats()) {

            throw new IllegalStateException(
                    "Flight inventory is inconsistent"
            );
        }

        flight.setAvailableSeats(restoredSeats);

        reservation.setStatus(ReservationStatus.RELEASED);

        reservation.setReleasedAt(Instant.now());

        flightCache.evictAfterCommit(flightId);

        // Managed entities are automatically persisted
        // through Hibernate dirty checking.

        return toResponse(reservation);
    }

    // ==========================
    // Retrieve Reservation
    // ==========================

    @Transactional(readOnly = true)
    public SeatReservationResponse getReservation(
            Long flightId,
            UUID bookingId) {

        SeatReservation reservation =
                reservationRepository.findByBookingId(bookingId)
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND,
                                        "Reservation not found"
                                )
                        );

        if (!reservation.getFlightId().equals(flightId)) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Reservation not found for this flight"
            );
        }

        return toResponse(reservation);
    }

    // ==========================
    // Validation
    // ==========================

    private void validateExistingReservation(
            SeatReservation reservation,
            Long flightId,
            int seatCount) {

        if (!reservation.getFlightId().equals(flightId)
                || reservation.getSeatCount() != seatCount) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Booking ID was used with different reservation details"
            );
        }
    }

    // ==========================
    // Response Mapping
    // ==========================

    private SeatReservationResponse toResponse(
            SeatReservation reservation) {

        BigDecimal totalPrice =
                reservation.getUnitPrice().multiply(
                        BigDecimal.valueOf(
                                reservation.getSeatCount()
                        )
                );

        return new SeatReservationResponse(

                reservation.getBookingId(),
                reservation.getFlightId(),
                reservation.getSeatCount(),
                reservation.getUnitPrice(),
                totalPrice,
                reservation.getStatus(),
                reservation.getCreatedAt(),
                reservation.getReleasedAt()
        );
    }
}