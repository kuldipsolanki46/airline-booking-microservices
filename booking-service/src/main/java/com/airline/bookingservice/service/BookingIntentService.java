package com.airline.bookingservice.service;

import com.airline.bookingservice.dto.BookingRequest;
import com.airline.bookingservice.entity.Booking;
import com.airline.bookingservice.repository.BookingRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class BookingIntentService {

    private final BookingRepository bookingRepository;

    @Transactional
    public UUID createOrGetBooking(

            Long userId,

            UUID idempotencyKey,

            BookingRequest request

    ) {

        bookingRepository.insertIfAbsent(

                UUID.randomUUID(),

                userId,

                request.flightId(),

                request.seatCount(),

                idempotencyKey

        );

        Booking booking = bookingRepository

                .findByUserIdAndIdempotencyKey(
                        userId,
                        idempotencyKey
                )

                .orElseThrow(() ->
                        new IllegalStateException(
                                "Booking intent could not be loaded"
                        )
                );

        if (!booking.getFlightId().equals(request.flightId())

                || booking.getSeatCount() != request.seatCount()) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Idempotency key was used with different booking details"
            );
        }

        return booking.getId();
    }
}