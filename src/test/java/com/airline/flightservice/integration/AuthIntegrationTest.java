package com.airline.flightservice.integration;

import com.airline.flightservice.entity.Role;
import com.airline.flightservice.entity.User;
import com.airline.flightservice.repository.UserRepository;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.containers.PostgreSQLContainer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import java.util.Map;
import java.util.UUID;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT
)
class AuthIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:16-alpine");

    @LocalServerPort
    private int port;

    @Autowired
    private JwtEncoder jwtEncoder;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final HttpClient client =
            HttpClient.newHttpClient();

    private static final String PASSWORD =
            "TestPassword123!";

    // -------------------------------
    // Registration tests
    // -------------------------------

    @Test
    void shouldRegisterUser() throws Exception {

        String email = randomEmail();

        var response = register(email);

        assertThat(response.statusCode()).isEqualTo(201);

        JsonNode body = json(response);

        assertThat(body.get("email").asText())
                .isEqualTo(email);

        assertThat(body.get("role").asText())
                .isEqualTo("USER");

        assertThat(body.has("password")).isFalse();

        User user = userRepository.findByEmail(email)
                .orElseThrow();

        assertThat(user.getPassword())
                .isNotEqualTo(PASSWORD);

        assertThat(
                passwordEncoder.matches(
                        PASSWORD,
                        user.getPassword()
                )
        ).isTrue();
    }

    @Test
    void shouldRejectDuplicateEmail() throws Exception {

        String email = randomEmail();

        assertThat(register(email).statusCode())
                .isEqualTo(201);

        assertThat(register(email).statusCode())
                .isEqualTo(409);
    }

    @Test
    void shouldRejectInvalidRegistration()
            throws Exception {

        var response = post(
                "/auth/register",
                Map.of(
                        "name", "",
                        "email", "invalid-email",
                        "password", "123"
                )
        );

        assertThat(response.statusCode()).isEqualTo(400);
    }

    // -------------------------------
    // Authentication tests
    // -------------------------------

    @Test
    void shouldLoginWithValidCredentials()
            throws Exception {

        String email = createUser();

        var response = login(email, PASSWORD);

        assertThat(response.statusCode()).isEqualTo(200);

        JsonNode body = json(response);

        assertThat(body.get("accessToken").asText())
                .isNotBlank();

        assertThat(body.get("refreshToken").asText())
                .isNotBlank();

        assertThat(body.get("tokenType").asText())
                .isEqualTo("Bearer");

        assertThat(body.get("expiresIn").asLong())
                .isEqualTo(900);
    }

    @Test
    void shouldRejectIncorrectPassword()
            throws Exception {

        String email = createUser();

        assertThat(
                login(email, "WrongPassword").statusCode()
        ).isEqualTo(401);
    }

    @Test
    void shouldRejectUnknownUser() throws Exception {

        assertThat(
                login(randomEmail(), PASSWORD).statusCode()
        ).isEqualTo(401);
    }

    @Test
    void shouldRejectDisabledUser() throws Exception {

        String email = createUser();

        User user = userRepository.findByEmail(email)
                .orElseThrow();

        user.setEnabled(false);

        userRepository.saveAndFlush(user);

        assertThat(login(email, PASSWORD).statusCode())
                .isEqualTo(401);
    }

    @Test
    void shouldAccessProfileWithValidToken()
            throws Exception {

        String email = createUser();

        String token = accessToken(email);

        var response = get("/auth/me", token);

        assertThat(response.statusCode()).isEqualTo(200);

        assertThat(json(response).get("email").asText())
                .isEqualTo(email);
    }

    @Test
    void shouldRejectMissingToken() throws Exception {

        assertThat(get("/auth/me", null).statusCode())
                .isEqualTo(401);
    }

    @Test
    void shouldRejectInvalidToken() throws Exception {

        assertThat(
                get("/auth/me", "invalid-token").statusCode()
        ).isEqualTo(401);
    }

    // -------------------------------
    // Authorization tests
    // -------------------------------

    @Test
    void shouldAllowPublicFlightSearch()
            throws Exception {

        assertThat(get("/flights", null).statusCode())
                .isEqualTo(200);
    }

    @Test
    void shouldPreventUserFromDeletingFlight()
            throws Exception {

        String email = createUser();

        var response = delete(
                "/flights/999999999",
                accessToken(email)
        );

        assertThat(response.statusCode()).isEqualTo(403);
    }

    @Test
    void shouldAllowAdminToReachFlightService()
            throws Exception {

        String email = createUser();

        User user = userRepository.findByEmail(email)
                .orElseThrow();

        user.setRole(Role.ADMIN);

        userRepository.saveAndFlush(user);

        var response = delete(
                "/flights/999999999",
                accessToken(email)
        );

        assertThat(response.statusCode()).isEqualTo(404);
    }

    // -------------------------------
    // Refresh token tests
    // -------------------------------

    @Test
    void shouldRotateRefreshToken()
            throws Exception {

        String email = createUser();

        JsonNode original = json(login(email, PASSWORD));

        String oldRefreshToken =
                original.get("refreshToken").asText();

        var response = refresh(oldRefreshToken);

        assertThat(response.statusCode()).isEqualTo(200);

        String newRefreshToken =
                json(response).get("refreshToken").asText();

        assertThat(newRefreshToken)
                .isNotEqualTo(oldRefreshToken);

        assertThat(refresh(oldRefreshToken).statusCode())
                .isEqualTo(401);

        assertThat(refresh(newRefreshToken).statusCode())
                .isEqualTo(200);
    }

    @Test
    void shouldRejectUnknownRefreshToken()
            throws Exception {

        assertThat(
                refresh("unknown-refresh-token").statusCode()
        ).isEqualTo(401);
    }

    @Test
    void shouldRevokeRefreshTokenOnLogout()
            throws Exception {

        String email = createUser();

        String refreshToken =
                json(login(email, PASSWORD))
                        .get("refreshToken")
                        .asText();

        var response = post(
                "/auth/logout",
                Map.of("refreshToken", refreshToken)
        );

        assertThat(response.statusCode()).isEqualTo(204);

        assertThat(refresh(refreshToken).statusCode())
                .isEqualTo(401);
    }

    // -------------------------------
    // Helper methods
    // -------------------------------

    private String randomEmail() {

        return UUID.randomUUID() + "@example.com";
    }

    private String createUser() throws Exception {

        String email = randomEmail();

        assertThat(register(email).statusCode())
                .isEqualTo(201);

        return email;
    }

    private String accessToken(String email)
            throws Exception {

        var response = login(email, PASSWORD);

        assertThat(response.statusCode()).isEqualTo(200);

        return json(response)
                .get("accessToken")
                .asText();
    }

    private HttpResponse<String> register(String email)
            throws Exception {

        return post(
                "/auth/register",
                Map.of(
                        "name", "Test User",
                        "email", email,
                        "password", PASSWORD
                )
        );
    }

    private HttpResponse<String> login(
            String email,
            String password) throws Exception {

        return post(
                "/auth/login",
                Map.of(
                        "email", email,
                        "password", password
                )
        );
    }

    private HttpResponse<String> refresh(String token)
            throws Exception {

        return post(
                "/auth/refresh",
                Map.of("refreshToken", token)
        );
    }

    private HttpResponse<String> post(
            String path,
            Map<String, String> body) throws Exception {

        HttpRequest request = HttpRequest.newBuilder()
                .uri(uri(path))
                .header("Content-Type", "application/json")
                .POST(
                        HttpRequest.BodyPublishers.ofString(
                                objectMapper.writeValueAsString(body)
                        )
                )
                .build();

        return client.send(
                request,
                HttpResponse.BodyHandlers.ofString()
        );
    }

    private HttpResponse<String> get(
            String path,
            String token) throws Exception {

        HttpRequest.Builder builder =
                HttpRequest.newBuilder()
                        .uri(uri(path))
                        .GET();

        if (token != null) {
            builder.header(
                    "Authorization",
                    "Bearer " + token
            );
        }

        return client.send(
                builder.build(),
                HttpResponse.BodyHandlers.ofString()
        );
    }

    private HttpResponse<String> delete(
            String path,
            String token) throws Exception {

        HttpRequest request = HttpRequest.newBuilder()
                .uri(uri(path))
                .header("Authorization", "Bearer " + token)
                .DELETE()
                .build();

        return client.send(
                request,
                HttpResponse.BodyHandlers.ofString()
        );
    }

    private JsonNode json(HttpResponse<String> response)
            throws Exception {

        return objectMapper.readTree(response.body());
    }

    private URI uri(String path) {

        return URI.create(
                "http://localhost:" + port + "/api/v1" + path
        );
    }

    @Test
    void shouldPreventConcurrentRefreshTokenReuse()
            throws Exception {

        String email = createUser();

        String token = json(login(email, PASSWORD))
                .get("refreshToken")
                .asText();

        ExecutorService executor =
                Executors.newFixedThreadPool(2);

        CountDownLatch ready = new CountDownLatch(2);

        CountDownLatch start = new CountDownLatch(1);

        try {

            Future<Integer> first = executor.submit(() -> {

                ready.countDown();

                start.await();

                return refresh(token).statusCode();
            });

            Future<Integer> second = executor.submit(() -> {

                ready.countDown();

                start.await();

                return refresh(token).statusCode();
            });

            assertThat(ready.await(5, TimeUnit.SECONDS))
                    .isTrue();

            start.countDown();

            int firstStatus =
                    first.get(30, TimeUnit.SECONDS);

            int secondStatus =
                    second.get(30, TimeUnit.SECONDS);

            assertThat(
                    new Integer[]{firstStatus, secondStatus}
            ).containsExactlyInAnyOrder(200, 401);

        } finally {

            start.countDown();

            executor.shutdownNow();
        }
    }

    @Test
    void shouldRejectExpiredJwt() throws Exception {

        String email = createUser();

        Instant now = Instant.now();

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("airline-api-test")
                .subject(email)
                .issuedAt(now.minusSeconds(1200))
                .expiresAt(now.minusSeconds(300))
                .claim("roles", List.of("USER"))
                .build();

        String expiredToken = jwtEncoder.encode(
                JwtEncoderParameters.from(
                        JwsHeader.with(MacAlgorithm.HS256).build(),
                        claims
                )
        ).getTokenValue();

        assertThat(
                get("/auth/me", expiredToken).statusCode()
        ).isEqualTo(401);
    }

    @Test
    void shouldRejectTamperedJwt() throws Exception {

        String email = createUser();

        String token = accessToken(email);

        String[] parts = token.split("\\.");

        String signature = parts[2];

        char replacement =
                signature.charAt(0) == 'A' ? 'B' : 'A';

        String modifiedSignature =
                replacement + signature.substring(1);

        String tamperedToken =
                parts[0] + "." +
                        parts[1] + "." +
                        modifiedSignature;

        assertThat(
                get("/auth/me", tamperedToken).statusCode()
        ).isEqualTo(401);
    }
}
