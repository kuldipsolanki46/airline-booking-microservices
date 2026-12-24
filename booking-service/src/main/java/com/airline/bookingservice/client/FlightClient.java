package com.airline.bookingservice.client;

import com.airline.bookingservice.dto.ReservationResponse;

import org.springframework.beans.factory.annotation.Value;

import org.springframework.http.MediaType;

import org.springframework.http.client.JdkClientHttpRequestFactory;

import org.springframework.stereotype.Component;

import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.http.HttpClient;

import java.time.Duration;

import java.util.Map;
import java.util.UUID;

@Component
public class FlightClient {

    private final RestClient restClient;

    public FlightClient(

            @Value("${app.flight-service.base-url}")
            String baseUrl,

            @Value("${app.flight-service.internal-password}")
            String internalPassword

    ) {

        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2))
                .build();

        JdkClientHttpRequestFactory requestFactory =
                new JdkClientHttpRequestFactory(httpClient);

        requestFactory.setReadTimeout(Duration.ofSeconds(5));

        this.restClient = RestClient.builder()

                .baseUrl(baseUrl)

                .requestFactory(requestFactory)

                .defaultHeaders(headers ->
                        headers.setBasicAuth(
                                "booking-service",
                                internalPassword
                        )
                )

                .build();
    }

    public ReservationResponse reserveSeats(

            Long flightId,
            UUID bookingId,
            int seatCount

    ) {

        ReservationResponse response = restClient.put()

                .uri(
                        "/internal/v1/flights/{flightId}/reservations/{bookingId}",
                        flightId,
                        bookingId
                )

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
    }

    public ReservationResponse releaseSeats(

            Long flightId,
            UUID bookingId

    ) {

        ReservationResponse response = restClient.delete()

                .uri(
                        "/internal/v1/flights/{flightId}/reservations/{bookingId}",
                        flightId,
                        bookingId
                )

                .retrieve()

                .body(ReservationResponse.class);

        if (response == null) {

            throw new RestClientException(
                    "Empty release response"
            );
        }

        return response;
    }

    public ReservationResponse getReservation(

            Long flightId,
            UUID bookingId

    ) {

        return restClient.get()

                .uri(
                        "/internal/v1/flights/{flightId}/reservations/{bookingId}",
                        flightId,
                        bookingId
                )

                .retrieve()

                .body(ReservationResponse.class);
    }
}