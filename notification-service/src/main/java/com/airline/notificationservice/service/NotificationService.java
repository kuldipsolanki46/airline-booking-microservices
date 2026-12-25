package com.airline.notificationservice.service;

import com.airline.notificationservice.dto.BookingEvent;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final JdbcTemplate jdbcTemplate;

    @Transactional
    public void processEvent(BookingEvent event) {

        String message = switch (event.eventType()) {

            case "BOOKING_CONFIRMED" ->
                    "Your booking for flight #"
                            + event.flightId()
                            + " has been confirmed. Seats: "
                            + event.seatCount();

            case "BOOKING_CANCELLED" ->
                    "Your booking for flight #"
                            + event.flightId()
                            + " has been cancelled.";

            default -> throw new IllegalArgumentException(
                    "Unsupported event type"
            );
        };

        int inserted = jdbcTemplate.update("""
                INSERT INTO notifications (
                    event_id,
                    user_id,
                    booking_id,
                    flight_id,
                    event_type,
                    message,
                    occurred_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (event_id)
                DO NOTHING
                """,

                event.eventId(),

                event.userId(),

                event.bookingId(),

                event.flightId(),

                event.eventType(),

                message,

                event.occurredAt()
        );

        if (inserted == 0) {

            log.info(
                    "Duplicate event ignored: {}",
                    event.eventId()
            );

            return;
        }

        log.info(
                "Notification created for event {}",
                event.eventId()
        );
    }
}