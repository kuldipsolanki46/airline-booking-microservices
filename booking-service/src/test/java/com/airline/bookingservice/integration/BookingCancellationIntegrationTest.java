package com.airline.bookingservice.integration;

import com.airline.bookingservice.client.FlightClient;
import com.airline.bookingservice.dto.BookingResponse;
import com.airline.bookingservice.dto.ReservationResponse;
import com.airline.bookingservice.entity.BookingStatus;
import com.airline.bookingservice.repository.BookingRepository;
import com.airline.bookingservice.service.BookingCancellationService;
import com.airline.bookingservice.service.BookingReconciliationService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.server.ResponseStatusException;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = {
        "app.booking.reconciliation-initial-delay-ms=3600000",
        "app.booking.reconciliation-delay-ms=3600000",
        "app.outbox.publisher-enabled=false"
})
@Testcontainers
class BookingCancellationIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:16-alpine");

    private static final Long USER_ID = 1L;

    private static final Long FLIGHT_ID = 1L;

    @Autowired
    private BookingCancellationService cancellationService;

    @Autowired
    private BookingReconciliationService reconciliationService;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private FlightClient flightClient;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @BeforeEach
    void setUp() {

        jdbcTemplate.update(
                "DELETE FROM booking_outbox"
        );

        jdbcTemplate.update(
                "DELETE FROM bookings"
        );
    }

    // ==========================
    // Test fixtures
    // ==========================

    private UUID createBooking(BookingStatus status) {

        UUID bookingId = UUID.randomUUID();

        BigDecimal unitPrice =
                status == BookingStatus.PENDING
                        ? null
                        : new BigDecimal("5000.00");

        BigDecimal totalPrice =
                unitPrice == null
                        ? null
                        : new BigDecimal("10000.00");

        jdbcTemplate.update("""
                INSERT INTO bookings (
                    id,
                    user_id,
                    flight_id,
                    idempotency_key,
                    seat_count,
                    unit_price,
                    total_price,
                    status,
                    created_at,
                    updated_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW(), NOW())
                """,
                bookingId,
                USER_ID,
                FLIGHT_ID,
                UUID.randomUUID(),
                2,
                unitPrice,
                totalPrice,
                status.name()
        );

        return bookingId;
    }

    private ReservationResponse releasedReservation(
            UUID bookingId,
            int seatCount) {

        BigDecimal unitPrice = seatCount == 0
                ? BigDecimal.ZERO
                : new BigDecimal("5000.00");

        return new ReservationResponse(
                bookingId,
                FLIGHT_ID,
                seatCount,
                unitPrice,
                unitPrice.multiply(
                        BigDecimal.valueOf(seatCount)
                ),
                "RELEASED",
                Instant.now(),
                Instant.now()
        );
    }

    private BookingStatus getPersistedStatus(UUID bookingId) {

        return bookingRepository.findById(bookingId)
                .orElseThrow()
                .getStatus();
    }

    // ==========================
    // Test 1: Normal cancellation
    // ==========================

    @Test
    void shouldCancelConfirmedBooking() {

        UUID bookingId =
                createBooking(BookingStatus.CONFIRMED);

        when(flightClient.releaseSeats(FLIGHT_ID, bookingId))
                .thenReturn(
                        releasedReservation(bookingId, 2)
                );

        cancellationService.requestCancellation(
                bookingId, USER_ID
        );

        assertThat(getPersistedStatus(bookingId))
                .isEqualTo(BookingStatus.CANCEL_PENDING);

        BookingResponse response =
                cancellationService.processCancellation(
                        bookingId, USER_ID
                );

        assertThat(response.status())
                .isEqualTo(BookingStatus.CANCELLED);

        assertThat(getPersistedStatus(bookingId))
                .isEqualTo(BookingStatus.CANCELLED);

        assertThat(response.failureReason()).isNull();
    }

    // ==========================
    // Test 2: Idempotent cancellation
    // ==========================

    @Test
    void shouldNotReleaseSeatsTwice() {

        UUID bookingId =
                createBooking(BookingStatus.CONFIRMED);

        when(flightClient.releaseSeats(FLIGHT_ID, bookingId))
                .thenReturn(
                        releasedReservation(bookingId, 2)
                );

        cancellationService.requestCancellation(
                bookingId, USER_ID
        );

        cancellationService.processCancellation(
                bookingId, USER_ID
        );

        cancellationService.requestCancellation(
                bookingId, USER_ID
        );

        BookingResponse response =
                cancellationService.processCancellation(
                        bookingId, USER_ID
                );

        assertThat(response.status())
                .isEqualTo(BookingStatus.CANCELLED);

        verify(flightClient, times(1))
                .releaseSeats(FLIGHT_ID, bookingId);
    }

    // ==========================
    // Test 3: Flight Service unavailable
    // ==========================

    @Test
    void shouldKeepCancellationPendingWhenFlightServiceFails() {

        UUID bookingId =
                createBooking(BookingStatus.CONFIRMED);

        when(flightClient.releaseSeats(FLIGHT_ID, bookingId))
                .thenThrow(
                        new ResourceAccessException(
                                "Simulated network failure"
                        )
                );

        cancellationService.requestCancellation(
                bookingId, USER_ID
        );

        BookingResponse response =
                cancellationService.processCancellation(
                        bookingId, USER_ID
                );

        assertThat(response.status())
                .isEqualTo(BookingStatus.CANCEL_PENDING);

        assertThat(response.failureReason())
                .isNotBlank();

        assertThat(getPersistedStatus(bookingId))
                .isEqualTo(BookingStatus.CANCEL_PENDING);
    }

    // ==========================
    // Test 4: Automatic recovery
    // ==========================

    @Test
    void shouldRecoverPendingCancellation() {

        UUID bookingId =
                createBooking(BookingStatus.CONFIRMED);

        when(flightClient.releaseSeats(FLIGHT_ID, bookingId))
                .thenThrow(
                        new ResourceAccessException(
                                "Flight Service unavailable"
                        )
                )
                .thenReturn(
                        releasedReservation(bookingId, 2)
                );

        cancellationService.requestCancellation(
                bookingId, USER_ID
        );

        cancellationService.processCancellation(
                bookingId, USER_ID
        );

        assertThat(getPersistedStatus(bookingId))
                .isEqualTo(BookingStatus.CANCEL_PENDING);

        reconciliationService.reconcilePendingBookings();

        assertThat(getPersistedStatus(bookingId))
                .isEqualTo(BookingStatus.CANCELLED);

        verify(flightClient, times(2))
                .releaseSeats(FLIGHT_ID, bookingId);
    }

    // ==========================
    // Test 5: Ownership protection
    // ==========================

    @Test
    void shouldRejectCancellationByAnotherUser() {

        UUID bookingId =
                createBooking(BookingStatus.CONFIRMED);

        assertThatThrownBy(() ->
                cancellationService.requestCancellation(
                        bookingId,
                        999L
                )
        )
                .isInstanceOfSatisfying(
                        ResponseStatusException.class,
                        exception ->
                                assertThat(
                                        exception.getStatusCode()
                                ).isEqualTo(HttpStatus.NOT_FOUND)
                );

        assertThat(getPersistedStatus(bookingId))
                .isEqualTo(BookingStatus.CONFIRMED);

        verifyNoInteractions(flightClient);
    }

    // ==========================
    // Test 6: Cancellation tombstone
    // ==========================

    @Test
    void shouldCancelPendingBookingWithoutReservedSeats() {

        UUID bookingId =
                createBooking(BookingStatus.PENDING);

        when(flightClient.releaseSeats(FLIGHT_ID, bookingId))
                .thenReturn(
                        releasedReservation(bookingId, 0)
                );

        cancellationService.requestCancellation(
                bookingId, USER_ID
        );

        BookingResponse response =
                cancellationService.processCancellation(
                        bookingId, USER_ID
                );

        assertThat(response.status())
                .isEqualTo(BookingStatus.CANCELLED);
    }

    // ==========================
    // Test 7: Invalid release response
    // ==========================

    @Test
    void shouldNotCancelWhenReleaseResponseIsInconsistent() {

        UUID bookingId =
                createBooking(BookingStatus.CONFIRMED);

        when(flightClient.releaseSeats(FLIGHT_ID, bookingId))
                .thenReturn(
                        releasedReservation(bookingId, 0)
                );

        cancellationService.requestCancellation(
                bookingId, USER_ID
        );

        BookingResponse response =
                cancellationService.processCancellation(
                        bookingId, USER_ID
                );

        assertThat(response.status())
                .isEqualTo(BookingStatus.CANCEL_PENDING);

        assertThat(response.failureReason())
                .isNotBlank();
    }
}