package com.airline.bookingservice.service;

import com.airline.bookingservice.dto.OutboxMessage;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.jdbc.core.JdbcTemplate;

import org.springframework.kafka.core.KafkaTemplate;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Slf4j
@Service
@RequiredArgsConstructor
public class OutboxPublishingService {

    private static final String TOPIC =
            "booking.events.v1";

    private final JdbcTemplate jdbcTemplate;

    private final KafkaTemplate<String, String> kafkaTemplate;

    @Transactional
    public boolean publishNextEvent() {

        List<OutboxMessage> events =
                jdbcTemplate.query("""
                        SELECT
                            o.event_id,
                            o.booking_id,
                            o.payload::TEXT AS payload
                        FROM booking_outbox o
                        WHERE o.published_at IS NULL
                          AND NOT EXISTS (
                              SELECT 1
                              FROM booking_outbox earlier
                              WHERE earlier.booking_id = o.booking_id
                                AND earlier.sequence_id < o.sequence_id
                                AND earlier.published_at IS NULL
                          )
                        ORDER BY o.sequence_id
                        LIMIT 1
                        FOR UPDATE OF o SKIP LOCKED
                        """,

                        (rs, rowNum) -> new OutboxMessage(

                                rs.getObject(
                                        "event_id",
                                        UUID.class
                                ),

                                rs.getObject(
                                        "booking_id",
                                        UUID.class
                                ),

                                rs.getString("payload")
                        )
                );

        if (events.isEmpty()) {

            return false;
        }

        OutboxMessage event = events.getFirst();

        try {

            var result = kafkaTemplate.send(

                    TOPIC,

                    event.bookingId().toString(),

                    event.payload()

            ).get(12, TimeUnit.SECONDS);

            jdbcTemplate.update("""
                    UPDATE booking_outbox
                    SET published_at = NOW()
                    WHERE event_id = ?
                      AND published_at IS NULL
                    """,
                    event.eventId()
            );

            log.info(
                    "Published event {} to partition {} at offset {}",
                    event.eventId(),
                    result.getRecordMetadata().partition(),
                    result.getRecordMetadata().offset()
            );

            return true;

        } catch (InterruptedException exception) {

            Thread.currentThread().interrupt();

            throw new IllegalStateException(
                    "Outbox publishing interrupted",
                    exception
            );

        } catch (ExecutionException | TimeoutException exception) {

            throw new IllegalStateException(
                    "Kafka acknowledgement failed",
                    exception
            );
        }
    }
}