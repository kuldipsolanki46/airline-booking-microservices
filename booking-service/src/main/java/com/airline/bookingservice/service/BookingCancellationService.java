package com.airline.bookingservice.service;

import com.airline.bookingservice.client.FlightClient;
import com.airline.bookingservice.dto.BookingResponse;
import com.airline.bookingservice.dto.ReservationResponse;
import com.airline.bookingservice.entity.Booking;
import com.airline.bookingservice.entity.BookingStatus;
import com.airline.bookingservice.repository.BookingRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class BookingCancellationService {

    private final BookingRepository bookingRepository;

    private final FlightClient flightClient;

    private final BookingOutboxService bookingOutboxService;

    // ==========================
    // Persist cancellation intent
    // ==========================

    @Transactional
    public void requestCancellation(
            UUID bookingId,
            Long userId) {

        Booking booking = findOwnedBookingForUpdate(
                bookingId,
                userId
        );

        if (booking.getStatus() == BookingStatus.CANCELLED
                || booking.getStatus() == BookingStatus.CANCEL_PENDING) {

            return;
        }

        if (booking.getStatus() == BookingStatus.REJECTED) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Rejected booking cannot be cancelled"
            );
        }

        booking.setStatus(BookingStatus.CANCEL_PENDING);

        booking.setFailureReason(null);

        booking.setUpdatedAt(Instant.now());
    }

    // ==========================
    // Execute cancellation
    // ==========================

    @Transactional
    public BookingResponse processCancellation(
            UUID bookingId,
            Long userId) {

        Booking booking = findOwnedBookingForUpdate(
                bookingId,
                userId
        );

        // Idempotent retry.
        if (booking.getStatus() == BookingStatus.CANCELLED) {

            return BookingResponse.from(booking);
        }

        if (booking.getStatus() != BookingStatus.CANCEL_PENDING) {

            return BookingResponse.from(booking);
        }

        try {

            ReservationResponse reservation =
                    flightClient.releaseSeats(
                            booking.getFlightId(),
                            booking.getId()
                    );

            // Never mark a booking cancelled unless
            // Flight Service confirms the release.

            if (!isValidRelease(booking, reservation)) {

                booking.setFailureReason(
                        "Invalid release response from Flight Service"
                );

            } else {

                booking.setStatus(
                        BookingStatus.CANCELLED
                );

                booking.setFailureReason(null);

                bookingOutboxService.enqueue(booking);

                log.info(
                        "Booking cancelled successfully: {}",
                        bookingId
                );
            }

        } catch (RestClientException exception) {

            // Flight Service may be down, or the HTTP
            // response may have been lost.
            //
            // Keep the cancellation pending so it
            // can be retried safely.

            booking.setFailureReason(
                    "Seat release could not be confirmed; retry pending"
            );

            log.warn(
                    "Cancellation remains pending for booking {}: {}",
                    bookingId,
                    exception.getClass().getSimpleName()
            );
        }

        booking.setUpdatedAt(Instant.now());

        return BookingResponse.from(booking);
    }

    // ==========================
    // Validate release response
    // ==========================

    private boolean isValidRelease(
            Booking booking,
            ReservationResponse reservation) {

        if (reservation == null) {
            return false;
        }

        if (!booking.getId().equals(reservation.bookingId())
                || !booking.getFlightId().equals(
                reservation.flightId()
        )
                || !"RELEASED".equals(reservation.status())) {

            return false;
        }

        // For previously confirmed bookings,
        // ensure the correct number of seats was released.

        if (booking.getUnitPrice() != null) {

            return Integer.valueOf(booking.getSeatCount())
                    .equals(reservation.seatCount());
        }

        // A pending booking may have never reserved seats.
        // Flight Service can therefore return a zero-seat
        // cancellation tombstone.

        return Integer.valueOf(0).equals(reservation.seatCount())
                || Integer.valueOf(booking.getSeatCount())
                .equals(reservation.seatCount());
    }

    // ==========================
    // Ownership and row locking
    // ==========================

    private Booking findOwnedBookingForUpdate(
            UUID bookingId,
            Long userId) {

        return bookingRepository
                .findByIdForUpdate(bookingId, userId)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Booking not found"
                        )
                );
    }
}