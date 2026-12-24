package com.airline.bookingservice.client;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;

import lombok.RequiredArgsConstructor;

import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;

import org.springframework.stereotype.Component;

import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;

import java.net.URI;
import java.util.function.Function;

@Component
@RequiredArgsConstructor
public class FlightCallExecutor {

    private final CircuitBreaker flightCircuitBreaker;

    private final LoadBalancerClient loadBalancerClient;

    public <T> T execute(Function<URI, T> operation) {

        try {

            return flightCircuitBreaker.executeSupplier(() -> {

                ServiceInstance instance =
                        loadBalancerClient.choose(
                                "flight-service"
                        );

                if (instance == null) {

                    throw new ResourceAccessException(
                            "No Flight Service instance available"
                    );
                }

                return operation.apply(
                        instance.getUri()
                );
            });

        } catch (CallNotPermittedException exception) {

            throw new RestClientException(
                    "Flight Service circuit breaker is open",
                    exception
            );
        }
    }
}