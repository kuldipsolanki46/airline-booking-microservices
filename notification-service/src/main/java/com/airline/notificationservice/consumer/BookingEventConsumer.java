package com.airline.notificationservice.consumer;

import com.airline.notificationservice.dto.BookingEvent;
import com.airline.notificationservice.service.NotificationService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.apache.kafka.clients.consumer.ConsumerRecord;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

import java.util.Set;

@Slf4j
@Component
@RequiredArgsConstructor
public class BookingEventConsumer {

    private final JsonMapper jsonMapper;

    private final NotificationService notificationService;

    private static final Set<String> SUPPORTED_EVENTS =
            Set.of(
                    "BOOKING_CONFIRMED",
                    "BOOKING_CANCELLED"
            );

    @KafkaListener(topics = "booking.events.v1")
    public void consume(
            ConsumerRecord<String, String> record
    ) {

        BookingEvent event;

        try {

            event = jsonMapper.readValue(
                    record.value(),
                    BookingEvent.class
            );

        } catch (Exception exception) {

            throw new IllegalArgumentException(
                    "Invalid booking event JSON",
                    exception
            );
        }

        validateEvent(event);

        if (!event.bookingId().toString()
                .equals(record.key())) {

            throw new IllegalArgumentException(
                    "Kafka key does not match booking ID"
            );
        }

        log.info(
                "Processing event {} from partition {} offset {}",
                event.eventId(),
                record.partition(),
                record.offset()
        );

        notificationService.processEvent(event);
    }

    private void validateEvent(BookingEvent event) {

        if (event == null

                || event.eventId() == null

                || event.bookingId() == null

                || event.userId() == null
                || event.userId() <= 0

                || event.flightId() == null
                || event.flightId() <= 0

                || event.seatCount() == null
                || event.seatCount() <= 0

                || event.occurredAt() == null

                || event.schemaVersion() == null
                || event.schemaVersion() != 1

                || event.eventType() == null
                || !SUPPORTED_EVENTS.contains(
                event.eventType()
        )) {

            throw new IllegalArgumentException(
                    "Invalid booking event"
            );
        }

        if ("BOOKING_CONFIRMED".equals(event.eventType())
                && (event.totalPrice() == null
                || event.totalPrice().signum() < 0)) {

            throw new IllegalArgumentException(
                    "Invalid confirmed booking price"
            );
        }
    }
}