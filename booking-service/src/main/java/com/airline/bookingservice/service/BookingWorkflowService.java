package com.airline.bookingservice.service;

import com.airline.bookingservice.client.FlightClient;

import com.airline.bookingservice.dto.BookingResponse;
import com.airline.bookingservice.dto.ReservationResponse;

import com.airline.bookingservice.entity.Booking;
import com.airline.bookingservice.entity.BookingStatus;

import com.airline.bookingservice.repository.BookingRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import org.springframework.web.server.ResponseStatusException;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class BookingWorkflowService {

    private final BookingRepository bookingRepository;

    private final FlightClient flightClient;

    private final BookingOutboxService bookingOutboxService;

    // ==========================
    // Process Booking
    // ==========================

    @Transactional
    public BookingResponse processBooking(
            UUID bookingId,
            Long userId) {

        Booking booking = bookingRepository

                .findByIdForUpdate(bookingId, userId)

                .orElseThrow(this::bookingNotFound);

        // Avoid processing an already completed booking.

        if (booking.getStatus() != BookingStatus.PENDING) {

            return BookingResponse.from(booking);
        }

        try {

            ReservationResponse reservation =
                    flightClient.reserveSeats(

                            booking.getFlightId(),
                            booking.getId(),
                            booking.getSeatCount()
                    );

            validateReservation(booking, reservation);

            booking.setUnitPrice(
                    reservation.unitPrice()
            );

            booking.setTotalPrice(
                    reservation.totalPrice()
            );

            booking.setStatus(BookingStatus.CONFIRMED);

            booking.setFailureReason(null);

            bookingOutboxService.enqueue(booking);

        } catch (RestClientResponseException exception) {

            int status = exception.getStatusCode().value();

            if (status == 404 || status == 409) {

                rejectSafely(booking, status);

            } else {

                booking.setFailureReason(
                        "Flight Service response requires reconciliation"
                );
            }

        } catch (RestClientException exception) {

            // Timeout or connection failure does not prove
            // that the remote reservation failed.

            booking.setFailureReason(
                    "Reservation outcome is pending verification"
            );
        }

        booking.setUpdatedAt(Instant.now());

        return BookingResponse.from(booking);
    }

    // ==========================
    // Safe Compensation
    // ==========================

    private void rejectSafely(
            Booking booking,
            int reservationErrorStatus) {

        try {

            ReservationResponse released =
                    flightClient.releaseSeats(

                            booking.getFlightId(),
                            booking.getId()
                    );

            if (!booking.getId().equals(released.bookingId())

                    || !booking.getFlightId()
                    .equals(released.flightId())

                    || !"RELEASED".equals(released.status())) {

                throw new RestClientException(
                        "Unexpected compensation response"
                );
            }

            markRejected(booking, reservationErrorStatus);

        } catch (RestClientResponseException exception) {

            // A flight that does not exist cannot hold inventory.
            // The generated flight ID is not reused.

            if (reservationErrorStatus == 404

                    && exception.getStatusCode().value() == 404) {

                markRejected(booking, 404);

            } else {

                booking.setFailureReason(
                        "Reservation compensation is pending"
                );
            }

        } catch (RestClientException exception) {

            booking.setFailureReason(
                    "Reservation compensation is pending"
            );
        }
    }

    private void markRejected(
            Booking booking,
            int status) {

        booking.setStatus(BookingStatus.REJECTED);

        booking.setFailureReason(
                status == 404
                        ? "Flight not found"
                        : "Seat reservation rejected"
        );
    }

    // ==========================
    // Response Validation
    // ==========================

    private void validateReservation(
            Booking booking,
            ReservationResponse reservation) {

        if (!booking.getId().equals(reservation.bookingId())

                || !booking.getFlightId()
                .equals(reservation.flightId())

                || booking.getSeatCount()
                != reservation.seatCount()

                || !"RESERVED".equals(reservation.status())

                || reservation.unitPrice() == null

                || reservation.totalPrice() == null

                || reservation.unitPrice().signum() < 0) {

            throw new RestClientException(
                    "Invalid reservation response"
            );
        }

        BigDecimal expectedTotal = reservation.unitPrice()

                .multiply(
                        BigDecimal.valueOf(
                                booking.getSeatCount()
                        )
                );

        if (expectedTotal.compareTo(reservation.totalPrice()) != 0) {

            throw new RestClientException(
                    "Invalid reservation total"
            );
        }
    }

    // ==========================
    // Read Operations
    // ==========================

    @Transactional(readOnly = true)
    public BookingResponse getBooking(
            UUID bookingId,
            Long userId) {

        return bookingRepository

                .findByIdAndUserId(
                        bookingId,
                        userId
                )

                .map(BookingResponse::from)

                .orElseThrow(this::bookingNotFound);
    }

    @Transactional(readOnly = true)
    public Page<BookingResponse> getMyBookings(
            Long userId,
            Pageable pageable) {

        return bookingRepository

                .findAllByUserId(userId, pageable)

                .map(BookingResponse::from);
    }

    private ResponseStatusException bookingNotFound() {

        return new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Booking not found"
        );
    }
}