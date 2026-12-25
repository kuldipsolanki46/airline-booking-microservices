package com.airline.bookingservice.client;

import com.airline.bookingservice.config.CircuitBreakerConfig;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;

import org.springframework.http.HttpStatus;

import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

import java.net.URI;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class FlightCallExecutorTest {

    private CircuitBreaker circuitBreaker;

    private LoadBalancerClient loadBalancerClient;

    private FlightCallExecutor executor;

    @BeforeEach
    void setUp() {

        circuitBreaker =
                new CircuitBreakerConfig()
                        .flightCircuitBreaker();

        loadBalancerClient =
                mock(LoadBalancerClient.class);

        executor = new FlightCallExecutor(
                circuitBreaker,
                loadBalancerClient
        );
    }

    @Test
    void shouldExecuteCallWhenCircuitIsClosed() {

        ServiceInstance instance =
                mock(ServiceInstance.class);

        URI uri = URI.create(
                "http://localhost:8082"
        );

        when(loadBalancerClient.choose("flight-service"))
                .thenReturn(instance);

        when(instance.getUri())
                .thenReturn(uri);

        String response = executor.execute(
                baseUri -> "Success"
        );

        assertThat(response)
                .isEqualTo("Success");

        assertThat(circuitBreaker.getState())
                .isEqualTo(CircuitBreaker.State.CLOSED);
    }

    @Test
    void shouldOpenCircuitAfterRepeatedFailures() {

        when(loadBalancerClient.choose("flight-service"))
                .thenReturn(null);

        for (int i = 0; i < 5; i++) {

            assertThatThrownBy(() ->
                    executor.execute(uri -> "Success")
            ).isInstanceOf(RestClientException.class);
        }

        assertThat(circuitBreaker.getState())
                .isEqualTo(CircuitBreaker.State.OPEN);

        // Sixth request should fail without attempting
        // service discovery again.

        assertThatThrownBy(() ->
                executor.execute(uri -> "Success")
        ).isInstanceOf(RestClientException.class)
                .hasMessageContaining("circuit breaker is open");

        verify(loadBalancerClient, times(5))
                .choose("flight-service");
    }

    @Test
    void shouldIgnoreBusinessConflicts() {

        ServiceInstance instance =
                mock(ServiceInstance.class);

        when(loadBalancerClient.choose("flight-service"))
                .thenReturn(instance);

        when(instance.getUri())
                .thenReturn(
                        URI.create("http://localhost:8082")
                );

        for (int i = 0; i < 10; i++) {

            assertThatThrownBy(() ->
                    executor.execute(uri -> {

                        throw new HttpClientErrorException(
                                HttpStatus.CONFLICT
                        );
                    })
            ).isInstanceOf(
                    HttpClientErrorException.class
            );
        }

        assertThat(circuitBreaker.getState())
                .isEqualTo(CircuitBreaker.State.CLOSED);
    }

    @Test
    void shouldCloseCircuitAfterSuccessfulRecovery() {

        circuitBreaker.transitionToOpenState();

        circuitBreaker.transitionToHalfOpenState();

        ServiceInstance instance =
                mock(ServiceInstance.class);

        when(loadBalancerClient.choose("flight-service"))
                .thenReturn(instance);

        when(instance.getUri())
                .thenReturn(
                        URI.create("http://localhost:8082")
                );

        executor.execute(uri -> "Success");

        executor.execute(uri -> "Success");

        assertThat(circuitBreaker.getState())
                .isEqualTo(CircuitBreaker.State.CLOSED);
    }
}