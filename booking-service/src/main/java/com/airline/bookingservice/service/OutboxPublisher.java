package com.airline.bookingservice.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import org.springframework.scheduling.annotation.Scheduled;

import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        name = "app.outbox.publisher-enabled",
        havingValue = "true",
        matchIfMissing = true
)
public class OutboxPublisher {

    private final OutboxPublishingService publishingService;

    @Scheduled(
            fixedDelayString =
                    "${app.outbox.poll-delay-ms:5000}",

            initialDelayString =
                    "${app.outbox.initial-delay-ms:10000}"
    )
    public void publishPendingEvents() {

        for (int i = 0; i < 10; i++) {

            try {

                if (!publishingService.publishNextEvent()) {

                    break;
                }

            } catch (RuntimeException exception) {

                log.warn(
                        "Outbox publishing failed; retry scheduled: {}",
                        exception.getClass().getSimpleName()
                );

                break;
            }
        }
    }
}