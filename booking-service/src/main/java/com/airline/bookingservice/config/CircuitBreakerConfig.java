package com.airline.bookingservice.config;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;

import lombok.extern.slf4j.Slf4j;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;

@Slf4j
@Configuration
public class CircuitBreakerConfig {

    @Bean
    public CircuitBreaker flightCircuitBreaker() {

        var config =
                io.github.resilience4j.circuitbreaker
                        .CircuitBreakerConfig.custom()

                        .slidingWindowSize(10)

                        .minimumNumberOfCalls(5)

                        .failureRateThreshold(50)

                        .waitDurationInOpenState(
                                Duration.ofSeconds(20)
                        )

                        .permittedNumberOfCallsInHalfOpenState(2)

                        .ignoreException(exception -> {

                            if (exception instanceof
                                    RestClientResponseException ex) {

                                int status =
                                        ex.getStatusCode().value();

                                return status == 400
                                        || status == 404
                                        || status == 409
                                        || status == 422;
                            }

                            return false;
                        })

                        .build();

        CircuitBreaker circuitBreaker =
                CircuitBreaker.of("flight-service", config);

        circuitBreaker.getEventPublisher()
                .onStateTransition(event ->
                        log.info(
                                "Flight Service circuit breaker: {}",
                                event.getStateTransition()
                        )
                );

        return circuitBreaker;
    }
}