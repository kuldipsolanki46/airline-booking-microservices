package com.airline.flightservice.integration;

import com.airline.flightservice.dto.FlightRequest;
import com.airline.flightservice.dto.SeatReservationRequest;
import com.airline.flightservice.dto.SeatReservationResponse;

import com.airline.flightservice.entity.ReservationStatus;

import com.airline.flightservice.repository.SeatReservationRepository;

import com.airline.flightservice.service.FlightService;
import com.airline.flightservice.service.SeatReservationService;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import com.airline.flightservice.cache.FlightCache;

import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest(
        properties = {
                "app.internal.booking-password=integration-test-only-password"
        }
)
@Testcontainers
class SeatReservationIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    private FlightService flightService;
    @MockitoBean
    private FlightCache flightCache;

    @Autowired
    private SeatReservationService reservationService;

    @Autowired
    private SeatReservationRepository reservationRepository;

    private static final AtomicInteger FLIGHT_SEQUENCE =
            new AtomicInteger(7000);

    // ==========================
    // Test Fixture
    // ==========================

    private Long createFlight(int totalSeats) {

        LocalDateTime departure =
                LocalDateTime.now().plusDays(3).withNano(0);

        FlightRequest request = FlightRequest.builder()

                .flightNumber(
                        "AI" + FLIGHT_SEQUENCE.incrementAndGet()
                )

                .source("Delhi")
                .destination("Mumbai")

                .departure(departure)
                .arrival(departure.plusHours(2))

                .totalSeats(totalSeats)
                .price(new BigDecimal("5000.00"))

                .build();

        return flightService.createFlight(request).getId();
    }

    // ==========================
    // Reservation
    // ==========================

    @Test
    void shouldReserveSeatsSuccessfully() {

        Long flightId = createFlight(10);

        UUID bookingId = UUID.randomUUID();

        SeatReservationResponse response =
                reservationService.reserveSeats(
                        flightId,
                        bookingId,
                        new SeatReservationRequest(3)
                );

        assertThat(response.status())
                .isEqualTo(ReservationStatus.RESERVED);

        assertThat(response.seatCount())
                .isEqualTo(3);

        assertThat(response.unitPrice())
                .isEqualByComparingTo("5000.00");

        assertThat(response.totalPrice())
                .isEqualByComparingTo("15000.00");

        assertThat(flightService.getAvailableSeats(flightId))
                .isEqualTo(7);
    }

    // ==========================
    // Idempotency
    // ==========================

    @Test
    void shouldNotDeductSeatsForDuplicateReservation() {

        Long flightId = createFlight(10);

        UUID bookingId = UUID.randomUUID();

        SeatReservationRequest request =
                new SeatReservationRequest(3);

        SeatReservationResponse first =
                reservationService.reserveSeats(
                        flightId, bookingId, request
                );

        SeatReservationResponse second =
                reservationService.reserveSeats(
                        flightId, bookingId, request
                );

        assertThat(first.bookingId())
                .isEqualTo(second.bookingId());

        assertThat(second.status())
                .isEqualTo(ReservationStatus.RESERVED);

        assertThat(flightService.getAvailableSeats(flightId))
                .isEqualTo(7);
    }

    @Test
    void shouldRejectDuplicateBookingIdWithDifferentSeatCount() {

        Long flightId = createFlight(10);

        UUID bookingId = UUID.randomUUID();

        reservationService.reserveSeats(
                flightId,
                bookingId,
                new SeatReservationRequest(3)
        );

        ResponseStatusException exception = assertThrows(

                ResponseStatusException.class,

                () -> reservationService.reserveSeats(
                        flightId,
                        bookingId,
                        new SeatReservationRequest(5)
                )
        );

        assertThat(exception.getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);

        assertThat(flightService.getAvailableSeats(flightId))
                .isEqualTo(7);
    }

    @Test
    void shouldRejectReservationWhenInsufficientSeats() {

        Long flightId = createFlight(2);

        UUID bookingId = UUID.randomUUID();

        ResponseStatusException exception = assertThrows(

                ResponseStatusException.class,

                () -> reservationService.reserveSeats(
                        flightId,
                        bookingId,
                        new SeatReservationRequest(3)
                )
        );

        assertThat(exception.getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);

        assertThat(flightService.getAvailableSeats(flightId))
                .isEqualTo(2);

        assertThat(reservationRepository.findByBookingId(bookingId))
                .isEmpty();
    }

    // ==========================
    // Release
    // ==========================

    @Test
    void shouldReleaseSeatsOnlyOnce() {

        Long flightId = createFlight(10);

        UUID bookingId = UUID.randomUUID();

        reservationService.reserveSeats(
                flightId,
                bookingId,
                new SeatReservationRequest(3)
        );

        SeatReservationResponse firstRelease =
                reservationService.releaseSeats(
                        flightId, bookingId
                );

        SeatReservationResponse secondRelease =
                reservationService.releaseSeats(
                        flightId, bookingId
                );

        assertThat(firstRelease.status())
                .isEqualTo(ReservationStatus.RELEASED);

        assertThat(secondRelease.status())
                .isEqualTo(ReservationStatus.RELEASED);

        assertThat(secondRelease.releasedAt())
                .isNotNull();

        assertThat(flightService.getAvailableSeats(flightId))
                .isEqualTo(10);
    }

    @Test
    void shouldRejectReservationAfterRelease() {

        Long flightId = createFlight(10);

        UUID bookingId = UUID.randomUUID();

        SeatReservationRequest request =
                new SeatReservationRequest(3);

        reservationService.reserveSeats(
                flightId, bookingId, request
        );

        reservationService.releaseSeats(
                flightId, bookingId
        );

        ResponseStatusException exception = assertThrows(

                ResponseStatusException.class,

                () -> reservationService.reserveSeats(
                        flightId, bookingId, request
                )
        );

        assertThat(exception.getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);

        assertThat(flightService.getAvailableSeats(flightId))
                .isEqualTo(10);
    }

    // ==========================
    // Reservation History
    // ==========================

    @Test
    void shouldRejectFlightDeletionAfterReservationRelease() {

        Long flightId = createFlight(10);

        UUID bookingId = UUID.randomUUID();

        reservationService.reserveSeats(
                flightId,
                bookingId,
                new SeatReservationRequest(3)
        );

        reservationService.releaseSeats(
                flightId, bookingId
        );

        ResponseStatusException exception = assertThrows(

                ResponseStatusException.class,

                () -> flightService.deleteFlight(flightId)
        );

        assertThat(exception.getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);

        assertThat(flightService.getAvailableSeats(flightId))
                .isEqualTo(10);
    }

    // ==========================
    // Concurrent Reservations
    // ==========================

    @Test
    void shouldPreventOverbookingUnderConcurrentRequests()
            throws Exception {

        Long flightId = createFlight(1);

        UUID bookingId1 = UUID.randomUUID();
        UUID bookingId2 = UUID.randomUUID();

        ExecutorService executor =
                Executors.newFixedThreadPool(2);

        CountDownLatch ready = new CountDownLatch(2);

        CountDownLatch start = new CountDownLatch(1);

        try {

            Callable<Boolean> task1 = () -> {

                ready.countDown();

                start.await();

                return attemptReservation(
                        flightId, bookingId1
                );
            };

            Callable<Boolean> task2 = () -> {

                ready.countDown();

                start.await();

                return attemptReservation(
                        flightId, bookingId2
                );
            };

            Future<Boolean> result1 = executor.submit(task1);

            Future<Boolean> result2 = executor.submit(task2);

            assertThat(ready.await(10, TimeUnit.SECONDS))
                    .isTrue();

            // Allow both threads to proceed.

            start.countDown();

            boolean success1 =
                    result1.get(15, TimeUnit.SECONDS);

            boolean success2 =
                    result2.get(15, TimeUnit.SECONDS);

            int successfulReservations =
                    (success1 ? 1 : 0)
                            + (success2 ? 1 : 0);

            assertThat(successfulReservations)
                    .isEqualTo(1);

            assertThat(flightService.getAvailableSeats(flightId))
                    .isZero();

            assertThat(
                    reservationRepository.findByBookingId(bookingId1)
                            .isPresent()
            ).isEqualTo(success1);

            assertThat(
                    reservationRepository.findByBookingId(bookingId2)
                            .isPresent()
            ).isEqualTo(success2);

        } finally {

            start.countDown();
            executor.shutdownNow();
        }
    }

    private boolean attemptReservation(
            Long flightId,
            UUID bookingId) {

        try {

            reservationService.reserveSeats(
                    flightId,
                    bookingId,
                    new SeatReservationRequest(1)
            );

            return true;

        } catch (ResponseStatusException exception) {

            if (exception.getStatusCode()
                    .equals(HttpStatus.CONFLICT)) {

                return false;
            }

            throw exception;
        }
    }
}