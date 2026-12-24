package com.airline.bookingservice.client;

import com.airline.bookingservice.dto.ReservationResponse;

import org.springframework.beans.factory.annotation.Value;

import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;

import org.springframework.stereotype.Component;

import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.net.http.HttpClient;

import java.time.Duration;

import java.util.Map;
import java.util.UUID;

@Component
public class FlightClient {

    private static final String RESERVATION_PATH =
            "/internal/v1/flights/{flightId}/reservations/{bookingId}";

    private final RestClient restClient;

    private final FlightCallExecutor flightCallExecutor;

    public FlightClient(

            FlightCallExecutor flightCallExecutor,

            @Value("${app.flight-service.internal-password}")
            String internalPassword

    ) {

        this.flightCallExecutor = flightCallExecutor;

        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2))
                .build();

        JdkClientHttpRequestFactory requestFactory =
                new JdkClientHttpRequestFactory(httpClient);

        requestFactory.setReadTimeout(
                Duration.ofSeconds(5)
        );

        this.restClient = RestClient.builder()

                .requestFactory(requestFactory)

                .defaultHeaders(headers ->
                        headers.setBasicAuth(
                                "booking-service",
                                internalPassword
                        )
                )

                .build();
    }

    // ==========================
    // Reserve seats
    // ==========================

    public ReservationResponse reserveSeats(

            Long flightId,
            UUID bookingId,
            int seatCount

    ) {

        return flightCallExecutor.execute(baseUri -> {

            ReservationResponse response = restClient.put()

                    .uri(buildReservationUri(
                            baseUri,
                            flightId,
                            bookingId
                    ))

                    .contentType(MediaType.APPLICATION_JSON)

                    .body(Map.of("seatCount", seatCount))

                    .retrieve()

                    .body(ReservationResponse.class);

            if (response == null) {

                throw new RestClientException(
                        "Empty reservation response"
                );
            }

            return response;
        });
    }

    // ==========================
    // Release seats
    // ==========================

    public ReservationResponse releaseSeats(

            Long flightId,
            UUID bookingId

    ) {

        return flightCallExecutor.execute(baseUri -> {

            ReservationResponse response =
                    restClient.delete()

                            .uri(buildReservationUri(
                                    baseUri,
                                    flightId,
                                    bookingId
                            ))

                            .retrieve()

                            .body(ReservationResponse.class);

            if (response == null) {

                throw new RestClientException(
                        "Empty release response"
                );
            }

            return response;
        });
    }

    // ==========================
    // Get reservation
    // ==========================

    public ReservationResponse getReservation(

            Long flightId,
            UUID bookingId

    ) {

        return flightCallExecutor.execute(baseUri -> {

            ReservationResponse response = restClient.get()

                    .uri(buildReservationUri(
                            baseUri,
                            flightId,
                            bookingId
                    ))

                    .retrieve()

                    .body(ReservationResponse.class);

            if (response == null) {

                throw new RestClientException(
                        "Empty reservation response"
                );
            }

            return response;
        });
    }

    // ==========================
    // URI builder
    // ==========================

    private URI buildReservationUri(

            URI baseUri,
            Long flightId,
            UUID bookingId

    ) {

        return UriComponentsBuilder
                .fromUri(baseUri)

                .path(RESERVATION_PATH)

                .buildAndExpand(
                        flightId,
                        bookingId
                )

                .toUri();
    }
}