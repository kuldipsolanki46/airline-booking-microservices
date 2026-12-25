package com.airline.bookingservice.service;

import com.airline.bookingservice.entity.Booking;
import com.airline.bookingservice.entity.BookingStatus;

import lombok.RequiredArgsConstructor;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class BookingOutboxService {

    private final JdbcTemplate jdbcTemplate;

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(Booking booking) {

        String eventType = switch (booking.getStatus()) {

            case CONFIRMED -> "BOOKING_CONFIRMED";

            case CANCELLED -> "BOOKING_CANCELLED";

            default -> throw new IllegalArgumentException(
                    "Unsupported booking event status"
            );
        };

        UUID eventId = UUID.randomUUID();

        jdbcTemplate.update("""
                INSERT INTO booking_outbox (
                    event_id,
                    booking_id,
                    event_type,
                    payload
                )
                VALUES (
                    ?,
                    ?,
                    ?,
                    jsonb_build_object(
                        'eventId', CAST(? AS UUID),
                        'eventType', CAST(? AS TEXT),
                        'schemaVersion', 1,
                        'bookingId', CAST(? AS UUID),
                        'userId', CAST(? AS BIGINT),
                        'flightId', CAST(? AS BIGINT),
                        'seatCount', CAST(? AS INTEGER),
                        'totalPrice', CAST(? AS NUMERIC),
                        'occurredAt', CURRENT_TIMESTAMP
                    )
                )
                ON CONFLICT (booking_id, event_type)
                DO NOTHING
                """,

                eventId,

                booking.getId(),

                eventType,

                eventId,

                eventType,

                booking.getId(),

                booking.getUserId(),

                booking.getFlightId(),

                booking.getSeatCount(),

                booking.getTotalPrice()
        );
    }
}