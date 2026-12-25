package com.airline.flightservice.service;

import com.airline.flightservice.entity.Booking;
import com.airline.flightservice.entity.BookingStatus;
import com.airline.flightservice.entity.Flight;
import com.airline.flightservice.entity.Role;
import com.airline.flightservice.entity.User;

import com.airline.flightservice.repository.BookingRepository;
import com.airline.flightservice.repository.FlightRepository;
import com.airline.flightservice.repository.UserRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.ActiveProfiles;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import java.time.Duration;
import java.time.LocalDateTime;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT
)
class BookingIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:16-alpine");

    private static final String PASSWORD = "TestPassword123!";

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private FlightRepository flightRepository;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private String userToken;
    private String secondUserToken;
    private String adminToken;

    // ==================== SETUP ====================

    @BeforeEach
    void setUp() throws Exception {

        userToken = createUserAndLogin(Role.USER);

        secondUserToken = createUserAndLogin(Role.USER);

        adminToken = createUserAndLogin(Role.ADMIN);
    }

    // ==================== BOOKING CREATION ====================

    @Test
    void shouldCreateBookingAndDeductSeats() throws Exception {

        Flight flight = createFlight(10);

        HttpResponse<String> response = book(
                userToken,
                flight.getId(),
                3,
                newKey()
        );

        assertThat(response.statusCode()).isEqualTo(201);

        JsonNode body = json(response);

        assertThat(body.get("flightId").asLong())
                .isEqualTo(flight.getId());

        assertThat(body.get("seatCount").asInt())
                .isEqualTo(3);

        assertThat(body.get("status").asText())
                .isEqualTo("CONFIRMED");

        assertThat(body.get("unitPrice").decimalValue())
                .isEqualByComparingTo("5000.00");

        assertThat(body.get("totalPrice").decimalValue())
                .isEqualByComparingTo("15000.00");

        assertThat(availableSeats(flight.getId()))
                .isEqualTo(7);

        assertInventoryInvariant(flight.getId());
    }

    @Test
    void shouldRejectBookingWhenSeatsAreInsufficient()
            throws Exception {

        Flight flight = createFlight(2);

        HttpResponse<String> response = book(
                userToken,
                flight.getId(),
                3,
                newKey()
        );

        assertThat(response.statusCode()).isEqualTo(409);

        assertThat(availableSeats(flight.getId()))
                .isEqualTo(2);

        assertThat(bookingsForFlight(flight.getId()))
                .isEmpty();

        assertInventoryInvariant(flight.getId());
    }

    @Test
    void shouldRejectBookingForMissingFlight()
            throws Exception {

        HttpResponse<String> response = book(
                userToken,
                Long.MAX_VALUE,
                1,
                newKey()
        );

        assertThat(response.statusCode()).isEqualTo(404);
    }

    @Test
    void shouldRejectZeroSeats() throws Exception {

        Flight flight = createFlight(10);

        HttpResponse<String> response = book(
                userToken,
                flight.getId(),
                0,
                newKey()
        );

        assertThat(response.statusCode()).isEqualTo(400);

        assertThat(availableSeats(flight.getId()))
                .isEqualTo(10);
    }

    @Test
    void shouldRejectMoreThanNineSeats()
            throws Exception {

        Flight flight = createFlight(20);

        HttpResponse<String> response = book(
                userToken,
                flight.getId(),
                10,
                newKey()
        );

        assertThat(response.statusCode()).isEqualTo(400);

        assertThat(availableSeats(flight.getId()))
                .isEqualTo(20);
    }

    @Test
    void shouldRejectMissingIdempotencyKey()
            throws Exception {

        Flight flight = createFlight(10);

        HttpResponse<String> response = book(
                userToken,
                flight.getId(),
                2,
                null
        );

        assertThat(response.statusCode()).isEqualTo(400);

        assertThat(availableSeats(flight.getId()))
                .isEqualTo(10);
    }

    @Test
    void shouldRejectInvalidIdempotencyKey()
            throws Exception {

        Flight flight = createFlight(10);

        HttpResponse<String> response = book(
                userToken,
                flight.getId(),
                2,
                "invalid key!"
        );

        assertThat(response.statusCode()).isEqualTo(400);

        assertThat(bookingsForFlight(flight.getId()))
                .isEmpty();
    }

    // ==================== IDEMPOTENCY ====================

    @Test
    void shouldReturnExistingBookingForIdenticalRetry()
            throws Exception {

        Flight flight = createFlight(5);

        String key = newKey();

        HttpResponse<String> first = book(
                userToken,
                flight.getId(),
                5,
                key
        );

        HttpResponse<String> retry = book(
                userToken,
                flight.getId(),
                5,
                key
        );

        assertThat(first.statusCode()).isEqualTo(201);
        assertThat(retry.statusCode()).isEqualTo(200);

        assertThat(bookingId(first))
                .isEqualTo(bookingId(retry));

        assertThat(availableSeats(flight.getId()))
                .isZero();

        assertThat(bookingsForFlight(flight.getId()))
                .hasSize(1);

        assertInventoryInvariant(flight.getId());
    }

    @Test
    void shouldRejectSameKeyWithDifferentSeatCount()
            throws Exception {

        Flight flight = createFlight(10);

        String key = newKey();

        assertThat(book(
                userToken,
                flight.getId(),
                2,
                key
        ).statusCode()).isEqualTo(201);

        HttpResponse<String> conflict = book(
                userToken,
                flight.getId(),
                3,
                key
        );

        assertThat(conflict.statusCode()).isEqualTo(409);

        assertThat(availableSeats(flight.getId()))
                .isEqualTo(8);

        assertThat(bookingsForFlight(flight.getId()))
                .hasSize(1);
    }

    @Test
    void shouldAllowDifferentUsersToUseSameKey()
            throws Exception {

        Flight flight = createFlight(10);

        String key = newKey();

        HttpResponse<String> first = book(
                userToken,
                flight.getId(),
                2,
                key
        );

        HttpResponse<String> second = book(
                secondUserToken,
                flight.getId(),
                2,
                key
        );

        assertThat(first.statusCode()).isEqualTo(201);
        assertThat(second.statusCode()).isEqualTo(201);

        assertThat(bookingId(first))
                .isNotEqualTo(bookingId(second));

        assertThat(availableSeats(flight.getId()))
                .isEqualTo(6);

        assertInventoryInvariant(flight.getId());
    }

    // ==================== CONCURRENCY ====================

    @Test
    void shouldPreventOverbookingAcrossDifferentUsers()
            throws Exception {

        Flight flight = createFlight(1);

        List<HttpResponse<String>> responses = concurrently(

                () -> book(
                        userToken,
                        flight.getId(),
                        1,
                        newKey()
                ),

                () -> book(
                        secondUserToken,
                        flight.getId(),
                        1,
                        newKey()
                )
        );

        assertThat(responses)
                .extracting(response -> response.statusCode())
                .containsExactlyInAnyOrder(201, 409);

        assertThat(availableSeats(flight.getId()))
                .isZero();

        assertThat(bookingsForFlight(flight.getId()))
                .hasSize(1);

        assertInventoryInvariant(flight.getId());
    }

    @Test
    void shouldHandleConcurrentIdenticalRequests()
            throws Exception {

        Flight flight = createFlight(5);

        String key = newKey();

        List<HttpResponse<String>> responses = concurrently(

                () -> book(
                        userToken,
                        flight.getId(),
                        3,
                        key
                ),

                () -> book(
                        userToken,
                        flight.getId(),
                        3,
                        key
                )
        );

        assertThat(responses)
                .extracting(response -> response.statusCode())
                .containsExactlyInAnyOrder(201, 200);

        assertThat(bookingId(responses.get(0)))
                .isEqualTo(bookingId(responses.get(1)));

        assertThat(availableSeats(flight.getId()))
                .isEqualTo(2);

        assertThat(bookingsForFlight(flight.getId()))
                .hasSize(1);

        assertInventoryInvariant(flight.getId());
    }

    @Test
    void shouldRejectConcurrentKeyReuseAcrossDifferentFlights()
            throws Exception {

        Flight firstFlight = createFlight(5);

        Flight secondFlight = createFlight(5);

        String key = newKey();

        List<HttpResponse<String>> responses = concurrently(

                () -> book(
                        userToken,
                        firstFlight.getId(),
                        2,
                        key
                ),

                () -> book(
                        userToken,
                        secondFlight.getId(),
                        2,
                        key
                )
        );

        assertThat(responses)
                .extracting(response -> response.statusCode())
                .containsExactlyInAnyOrder(201, 409);

        int totalAvailableSeats =
                availableSeats(firstFlight.getId())
                        + availableSeats(secondFlight.getId());

        assertThat(totalAvailableSeats).isEqualTo(8);

        int totalBookings =
                bookingsForFlight(firstFlight.getId()).size()
                        + bookingsForFlight(secondFlight.getId()).size();

        assertThat(totalBookings).isEqualTo(1);

        assertInventoryInvariant(firstFlight.getId());
        assertInventoryInvariant(secondFlight.getId());
    }

    // ==================== CANCELLATION ====================

    @Test
    void shouldCancelBookingAndRestoreSeats()
            throws Exception {

        Flight flight = createFlight(10);

        HttpResponse<String> created = book(
                userToken,
                flight.getId(),
                3,
                newKey()
        );

        assertThat(created.statusCode()).isEqualTo(201);

        long id = bookingId(created);

        HttpResponse<String> cancelled = cancel(
                userToken,
                id
        );

        assertThat(cancelled.statusCode()).isEqualTo(200);

        assertThat(json(cancelled).get("status").asText())
                .isEqualTo("CANCELLED");

        assertThat(json(cancelled).get("cancelledAt").isNull())
                .isFalse();

        assertThat(availableSeats(flight.getId()))
                .isEqualTo(10);

        Booking booking = bookingRepository.findById(id)
                .orElseThrow();

        assertThat(booking.getStatus())
                .isEqualTo(BookingStatus.CANCELLED);

        assertInventoryInvariant(flight.getId());
    }

    @Test
    void shouldNotRestoreSeatsTwiceOnRepeatedCancellation()
            throws Exception {

        Flight flight = createFlight(10);

        HttpResponse<String> created = book(
                userToken,
                flight.getId(),
                4,
                newKey()
        );

        assertThat(created.statusCode()).isEqualTo(201);

        long id = bookingId(created);

        assertThat(cancel(userToken, id).statusCode())
                .isEqualTo(200);

        assertThat(cancel(userToken, id).statusCode())
                .isEqualTo(200);

        assertThat(availableSeats(flight.getId()))
                .isEqualTo(10);

        assertInventoryInvariant(flight.getId());
    }

    @Test
    void shouldHandleConcurrentCancellation()
            throws Exception {

        Flight flight = createFlight(10);

        HttpResponse<String> created = book(
                userToken,
                flight.getId(),
                4,
                newKey()
        );

        assertThat(created.statusCode()).isEqualTo(201);

        long id = bookingId(created);

        List<HttpResponse<String>> responses = concurrently(

                () -> cancel(userToken, id),

                () -> cancel(userToken, id)
        );

        assertThat(responses)
                .extracting(response -> response.statusCode())
                .containsExactly(200, 200);

        assertThat(availableSeats(flight.getId()))
                .isEqualTo(10);

        assertThat(
                bookingRepository.findById(id)
                        .orElseThrow()
                        .getStatus()
        ).isEqualTo(BookingStatus.CANCELLED);

        assertInventoryInvariant(flight.getId());
    }

    @Test
    void shouldReturnCancelledBookingOnOriginalKeyRetry()
            throws Exception {

        Flight flight = createFlight(5);

        String key = newKey();

        HttpResponse<String> created = book(
                userToken,
                flight.getId(),
                2,
                key
        );

        assertThat(created.statusCode()).isEqualTo(201);

        long id = bookingId(created);

        assertThat(cancel(userToken, id).statusCode())
                .isEqualTo(200);

        HttpResponse<String> retry = book(
                userToken,
                flight.getId(),
                2,
                key
        );

        assertThat(retry.statusCode()).isEqualTo(200);

        assertThat(bookingId(retry)).isEqualTo(id);

        assertThat(json(retry).get("status").asText())
                .isEqualTo("CANCELLED");

        assertThat(availableSeats(flight.getId()))
                .isEqualTo(5);
    }

    // ==================== AUTHORIZATION ====================

    @Test
    void shouldRejectAnonymousBooking() throws Exception {

        Flight flight = createFlight(5);

        HttpResponse<String> response = book(
                null,
                flight.getId(),
                2,
                newKey()
        );

        assertThat(response.statusCode()).isEqualTo(401);

        assertThat(availableSeats(flight.getId()))
                .isEqualTo(5);
    }

    @Test
    void shouldPreventReadingAnotherUsersBooking()
            throws Exception {

        Flight flight = createFlight(5);

        HttpResponse<String> created = book(
                userToken,
                flight.getId(),
                2,
                newKey()
        );

        assertThat(created.statusCode()).isEqualTo(201);

        long id = bookingId(created);

        HttpResponse<String> response = get(
                "/bookings/" + id,
                secondUserToken
        );

        assertThat(response.statusCode()).isEqualTo(404);
    }

    @Test
    void shouldPreventCancellingAnotherUsersBooking()
            throws Exception {

        Flight flight = createFlight(5);

        HttpResponse<String> created = book(
                userToken,
                flight.getId(),
                2,
                newKey()
        );

        assertThat(created.statusCode()).isEqualTo(201);

        long id = bookingId(created);

        HttpResponse<String> response = cancel(
                secondUserToken,
                id
        );

        assertThat(response.statusCode()).isEqualTo(404);

        assertThat(availableSeats(flight.getId()))
                .isEqualTo(3);

        assertInventoryInvariant(flight.getId());
    }

    @Test
    void shouldAllowUserToReadOwnBooking()
            throws Exception {

        Flight flight = createFlight(5);

        HttpResponse<String> created = book(
                userToken,
                flight.getId(),
                2,
                newKey()
        );

        assertThat(created.statusCode()).isEqualTo(201);

        long id = bookingId(created);

        HttpResponse<String> response = get(
                "/bookings/" + id,
                userToken
        );

        assertThat(response.statusCode()).isEqualTo(200);

        assertThat(bookingId(response)).isEqualTo(id);
    }

    @Test
    void shouldReturnOnlyAuthenticatedUsersBookings()
            throws Exception {

        Flight flight = createFlight(10);

        HttpResponse<String> first = book(
                userToken,
                flight.getId(),
                2,
                newKey()
        );

        HttpResponse<String> second = book(
                secondUserToken,
                flight.getId(),
                2,
                newKey()
        );

        assertThat(first.statusCode()).isEqualTo(201);
        assertThat(second.statusCode()).isEqualTo(201);

        HttpResponse<String> response = get(
                "/bookings?page=0&size=10",
                userToken
        );

        assertThat(response.statusCode()).isEqualTo(200);

        JsonNode content = json(response).get("content");

        assertThat(content.size()).isEqualTo(1);

        assertThat(content.get(0).get("id").asLong())
                .isEqualTo(bookingId(first));
    }

    @Test
    void shouldRejectUserAccessToAdminBookings()
            throws Exception {

        HttpResponse<String> response = get(
                "/admin/bookings",
                userToken
        );

        assertThat(response.statusCode()).isEqualTo(403);
    }

    @Test
    void shouldAllowAdminToReadAllBookings()
            throws Exception {

        HttpResponse<String> response = get(
                "/admin/bookings",
                adminToken
        );

        assertThat(response.statusCode()).isEqualTo(200);

        assertThat(json(response).get("content").isArray())
                .isTrue();
    }

    @Test
    void shouldRejectAdminUsingCustomerBookingEndpoint()
            throws Exception {

        Flight flight = createFlight(5);

        HttpResponse<String> response = book(
                adminToken,
                flight.getId(),
                2,
                newKey()
        );

        assertThat(response.statusCode()).isEqualTo(403);

        assertThat(availableSeats(flight.getId()))
                .isEqualTo(5);
    }

    // ==================== BUSINESS RULES ====================

    @Test
    void shouldPreserveOriginalBookingPrice()
            throws Exception {

        Flight flight = createFlight(10);

        HttpResponse<String> created = book(
                userToken,
                flight.getId(),
                2,
                newKey()
        );

        assertThat(created.statusCode()).isEqualTo(201);

        long id = bookingId(created);

        Flight updatedFlight = flightRepository
                .findById(flight.getId())
                .orElseThrow();

        updatedFlight.setPrice(new BigDecimal("8000.00"));

        flightRepository.saveAndFlush(updatedFlight);

        HttpResponse<String> response = get(
                "/bookings/" + id,
                userToken
        );

        assertThat(response.statusCode()).isEqualTo(200);

        JsonNode body = json(response);

        assertThat(body.get("unitPrice").decimalValue())
                .isEqualByComparingTo("5000.00");

        assertThat(body.get("totalPrice").decimalValue())
                .isEqualByComparingTo("10000.00");
    }

    @Test
    void shouldPreventDeletingFlightWithCancelledBookings()
            throws Exception {

        Flight flight = createFlight(5);

        HttpResponse<String> created = book(
                userToken,
                flight.getId(),
                2,
                newKey()
        );

        assertThat(created.statusCode()).isEqualTo(201);

        assertThat(
                cancel(userToken, bookingId(created))
                        .statusCode()
        ).isEqualTo(200);

        HttpResponse<String> response = send(
                "DELETE",
                "/flights/" + flight.getId(),
                adminToken,
                null,
                null
        );

        assertThat(response.statusCode()).isEqualTo(409);

        assertThat(flightRepository.existsById(flight.getId()))
                .isTrue();

        assertInventoryInvariant(flight.getId());
    }

    @Test
    void shouldRejectBookingAfterDeparture()
            throws Exception {

        Flight flight = createFlight(5);

        moveFlightToPast(flight.getId());

        HttpResponse<String> response = book(
                userToken,
                flight.getId(),
                2,
                newKey()
        );

        assertThat(response.statusCode()).isEqualTo(409);

        assertThat(availableSeats(flight.getId()))
                .isEqualTo(5);

        assertThat(bookingsForFlight(flight.getId()))
                .isEmpty();
    }

    @Test
    void shouldRejectCancellationAfterDeparture()
            throws Exception {

        Flight flight = createFlight(5);

        HttpResponse<String> created = book(
                userToken,
                flight.getId(),
                2,
                newKey()
        );

        assertThat(created.statusCode()).isEqualTo(201);

        moveFlightToPast(flight.getId());

        HttpResponse<String> response = cancel(
                userToken,
                bookingId(created)
        );

        assertThat(response.statusCode()).isEqualTo(409);

        assertThat(availableSeats(flight.getId()))
                .isEqualTo(3);

        assertInventoryInvariant(flight.getId());
    }

    // ==================== FIXTURE HELPERS ====================

    private Flight createFlight(int totalSeats) {

        LocalDateTime departure =
                LocalDateTime.now().plusDays(3).withNano(0);

        Flight flight = Flight.builder()
                .flightNumber(
                        "T" + UUID.randomUUID()
                                .toString()
                                .replace("-", "")
                                .substring(0, 12)
                                .toUpperCase()
                )
                .source("delhi")
                .destination("mumbai")
                .departure(departure)
                .arrival(departure.plusHours(2))
                .totalSeats(totalSeats)
                .availableSeats(totalSeats)
                .price(new BigDecimal("5000.00"))
                .build();

        return flightRepository.saveAndFlush(flight);
    }

    private String createUserAndLogin(Role role)
            throws Exception {

        String email =
                UUID.randomUUID() + "@example.com";

        HttpResponse<String> registered = send(
                "POST",
                "/auth/register",
                null,
                null,
                Map.of(
                        "name", "Booking Test User",
                        "email", email,
                        "password", PASSWORD
                )
        );

        assertThat(registered.statusCode())
                .as("User registration: %s", registered.body())
                .isEqualTo(201);

        if (role == Role.ADMIN) {

            User user = userRepository.findByEmail(email)
                    .orElseThrow();

            user.setRole(Role.ADMIN);

            userRepository.saveAndFlush(user);
        }

        HttpResponse<String> loggedIn = send(
                "POST",
                "/auth/login",
                null,
                null,
                Map.of(
                        "email", email,
                        "password", PASSWORD
                )
        );

        assertThat(loggedIn.statusCode())
                .as("User login: %s", loggedIn.body())
                .isEqualTo(200);

        return json(loggedIn)
                .get("accessToken")
                .asText();
    }

    private void moveFlightToPast(Long flightId) {

        Flight flight = flightRepository.findById(flightId)
                .orElseThrow();

        LocalDateTime departure =
                LocalDateTime.now().minusHours(3);

        flight.setDeparture(departure);

        flight.setArrival(departure.plusHours(2));

        flightRepository.saveAndFlush(flight);
    }

    private int availableSeats(Long flightId) {

        return flightRepository.findById(flightId)
                .orElseThrow()
                .getAvailableSeats();
    }

    private List<Booking> bookingsForFlight(Long flightId) {

        return bookingRepository.findByFlight_Id(flightId);
    }

    private void assertInventoryInvariant(Long flightId) {

        Flight flight = flightRepository.findById(flightId)
                .orElseThrow();

        int confirmedSeats = bookingsForFlight(flightId)
                .stream()
                .filter(booking ->
                        booking.getStatus()
                                == BookingStatus.CONFIRMED
                )
                .mapToInt(Booking::getSeatCount)
                .sum();

        assertThat(flight.getAvailableSeats())
                .isGreaterThanOrEqualTo(0);

        assertThat(flight.getAvailableSeats() + confirmedSeats)
                .isEqualTo(flight.getTotalSeats());
    }

    // ==================== CONCURRENCY HELPER ====================

    private List<HttpResponse<String>> concurrently(

            Callable<HttpResponse<String>> first,

            Callable<HttpResponse<String>> second

    ) throws Exception {

        ExecutorService executor =
                Executors.newFixedThreadPool(2);

        CountDownLatch ready = new CountDownLatch(2);

        CountDownLatch start = new CountDownLatch(1);

        try {

            Future<HttpResponse<String>> firstFuture =
                    executor.submit(() -> {

                        ready.countDown();

                        if (!start.await(10, TimeUnit.SECONDS)) {
                            throw new IllegalStateException(
                                    "Start gate timed out"
                            );
                        }

                        return first.call();
                    });

            Future<HttpResponse<String>> secondFuture =
                    executor.submit(() -> {

                        ready.countDown();

                        if (!start.await(10, TimeUnit.SECONDS)) {
                            throw new IllegalStateException(
                                    "Start gate timed out"
                            );
                        }

                        return second.call();
                    });

            assertThat(ready.await(10, TimeUnit.SECONDS))
                    .isTrue();

            start.countDown();

            return List.of(

                    firstFuture.get(30, TimeUnit.SECONDS),

                    secondFuture.get(30, TimeUnit.SECONDS)
            );

        } finally {

            start.countDown();

            executor.shutdownNow();
        }
    }

    // ==================== HTTP HELPERS ====================

    private HttpResponse<String> book(
            String token,
            Long flightId,
            int seatCount,
            String key
    ) throws Exception {

        return send(
                "POST",
                "/bookings",
                token,
                key,
                Map.of(
                        "flightId", flightId,
                        "seatCount", seatCount
                )
        );
    }

    private HttpResponse<String> cancel(
            String token,
            Long bookingId
    ) throws Exception {

        return send(
                "POST",
                "/bookings/" + bookingId + "/cancel",
                token,
                null,
                null
        );
    }

    private HttpResponse<String> get(
            String path,
            String token
    ) throws Exception {

        return send(
                "GET",
                path,
                token,
                null,
                null
        );
    }

    private HttpResponse<String> send(
            String method,
            String path,
            String token,
            String idempotencyKey,
            Object body
    ) throws Exception {

        HttpRequest.Builder builder = HttpRequest.newBuilder()

                .uri(URI.create(
                        "http://localhost:" + port
                                + "/api/v1" + path
                ))

                .timeout(Duration.ofSeconds(25))

                .header("Accept", "application/json");

        if (token != null) {

            builder.header(
                    "Authorization",
                    "Bearer " + token
            );
        }

        if (idempotencyKey != null) {

            builder.header(
                    "Idempotency-Key",
                    idempotencyKey
            );
        }

        if (body != null) {

            builder.header(
                    "Content-Type",
                    "application/json"
            );

            builder.method(
                    method,
                    HttpRequest.BodyPublishers.ofString(
                            objectMapper.writeValueAsString(body)
                    )
            );

        } else {

            builder.method(
                    method,
                    HttpRequest.BodyPublishers.noBody()
            );
        }

        return httpClient.send(
                builder.build(),
                HttpResponse.BodyHandlers.ofString()
        );
    }

    private JsonNode json(HttpResponse<String> response)
            throws Exception {

        return objectMapper.readTree(response.body());
    }

    private long bookingId(HttpResponse<String> response)
            throws Exception {

        return json(response).get("id").asLong();
    }

    private String newKey() {

        return UUID.randomUUID().toString();
    }

    @Test
    void shouldRollbackInventoryMutationAfterFlush() {

        Flight flight = createFlight(10);

        TransactionTemplate transactionTemplate =
                new TransactionTemplate(transactionManager);

        assertThatThrownBy(() ->

                transactionTemplate.executeWithoutResult(status -> {

                    Flight lockedFlight = flightRepository
                            .findByIdForUpdate(flight.getId())
                            .orElseThrow();

                    lockedFlight.setAvailableSeats(5);

                    flightRepository.flush();

                    throw new IllegalStateException(
                            "Simulated transaction failure"
                    );
                })

        ).isInstanceOf(IllegalStateException.class);

        assertThat(availableSeats(flight.getId()))
                .isEqualTo(10);

        assertInventoryInvariant(flight.getId());
    }
}
