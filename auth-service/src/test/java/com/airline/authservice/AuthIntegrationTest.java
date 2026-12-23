
package com.airline.authservice;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import org.junit.jupiter.api.Test;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;

import java.time.Duration;
import java.time.Instant;

import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT
)
class AuthIntegrationTest {

    @Container
    static final PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:16-alpine")
                    .withDatabaseName("auth_test_db")
                    .withUsername("test_user")
                    .withPassword("test_password");

    private static final String PASSWORD =
            "LocalTestPass123!";

    private static final String ISSUER =
            "airline-auth-service";

    private static final String AUDIENCE =
            "airline-api";

    private static final KeyPair KEY_PAIR =
            generateKeyPair();

    private static final Path KEY_DIRECTORY =
            createKeyDirectory();

    private static final ObjectMapper MAPPER =
            new ObjectMapper();

    private static final HttpClient HTTP =
            HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(5))
                    .build();

    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void configureProperties(
            DynamicPropertyRegistry registry) {

        registry.add(
                "spring.datasource.url",
                postgres::getJdbcUrl
        );

        registry.add(
                "spring.datasource.username",
                postgres::getUsername
        );

        registry.add(
                "spring.datasource.password",
                postgres::getPassword
        );

        registry.add(
                "app.jwt.private-key",
                () -> KEY_DIRECTORY
                        .resolve("private.pem")
                        .toUri()
                        .toString()
        );

        registry.add(
                "app.jwt.public-key",
                () -> KEY_DIRECTORY
                        .resolve("public.pem")
                        .toUri()
                        .toString()
        );
    }

    // ==========================================
    // Test infrastructure
    // ==========================================

    private static KeyPair generateKeyPair() {

        try {
            KeyPairGenerator generator =
                    KeyPairGenerator.getInstance("RSA");

            generator.initialize(2048);

            return generator.generateKeyPair();

        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static Path createKeyDirectory() {

        try {
            Path directory = Files.createTempDirectory(
                    "aero-auth-test-",
                    PosixFilePermissions.asFileAttribute(
                            PosixFilePermissions.fromString(
                                    "rwx------"
                            )
                    )
            );

            directory.toFile().deleteOnExit();

            writePem(
                    directory.resolve("private.pem"),
                    "PRIVATE KEY",
                    KEY_PAIR.getPrivate().getEncoded()
            );

            writePem(
                    directory.resolve("public.pem"),
                    "PUBLIC KEY",
                    KEY_PAIR.getPublic().getEncoded()
            );

            return directory;

        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static void writePem(
            Path path,
            String type,
            byte[] bytes) throws Exception {

        String encoded = Base64
                .getMimeEncoder(64, new byte[]{'\n'})
                .encodeToString(bytes);

        String pem =
                "-----BEGIN " + type + "-----\n"
                        + encoded
                        + "\n-----END " + type + "-----\n";

        Files.writeString(path, pem);

        Files.setPosixFilePermissions(
                path,
                PosixFilePermissions.fromString("rw-------")
        );

        path.toFile().deleteOnExit();
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    private String randomEmail() {
        return UUID.randomUUID() + "@example.com";
    }

    private HttpResponse<String> post(
            String path,
            Map<String, ?> body) throws Exception {

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url(path)))
                .timeout(Duration.ofSeconds(30))
                .header(
                        "Content-Type",
                        "application/json"
                )
                .POST(
                        HttpRequest.BodyPublishers.ofString(
                                MAPPER.writeValueAsString(body)
                        )
                )
                .build();

        return HTTP.send(
                request,
                HttpResponse.BodyHandlers.ofString()
        );
    }

    private HttpResponse<String> get(
            String path,
            String token) throws Exception {

        HttpRequest.Builder builder =
                HttpRequest.newBuilder()
                        .uri(URI.create(url(path)))
                        .timeout(Duration.ofSeconds(30))
                        .GET();

        if (token != null) {
            builder.header(
                    "Authorization",
                    "Bearer " + token
            );
        }

        return HTTP.send(
                builder.build(),
                HttpResponse.BodyHandlers.ofString()
        );
    }

    private JsonNode json(
            HttpResponse<String> response) {

        return MAPPER.readTree(response.body());
    }

    private void register(String email)
            throws Exception {

        HttpResponse<String> response = post(
                "/api/v1/auth/register",
                Map.of(
                        "name", "Test Customer",
                        "email", email,
                        "password", PASSWORD
                )
        );

        assertEquals(
                201,
                response.statusCode(),
                response.body()
        );
    }

    private JsonNode login(String email)
            throws Exception {

        HttpResponse<String> response = post(
                "/api/v1/auth/login",
                Map.of(
                        "email", email,
                        "password", PASSWORD
                )
        );

        assertEquals(
                200,
                response.statusCode(),
                response.body()
        );

        return json(response);
    }

    private JsonNode createAuthenticatedUser()
            throws Exception {

        String email = randomEmail();

        register(email);

        return login(email);
    }

    private HttpResponse<String> refresh(String token)
            throws Exception {

        return post(
                "/api/v1/auth/refresh",
                Map.of("refreshToken", token)
        );
    }

    private HttpResponse<String> logout(String token)
            throws Exception {

        return post(
                "/api/v1/auth/logout",
                Map.of("refreshToken", token)
        );
    }

    private String createSignedToken(
            JsonNode loginResponse,
            String issuer,
            String audience,
            Instant expiration,
            KeyPair signingKey) throws Exception {

        SignedJWT original = SignedJWT.parse(
                loginResponse
                        .get("accessToken")
                        .asText()
        );

        JWTClaimsSet originalClaims =
                original.getJWTClaimsSet();

        Instant issuedAt = Instant.now();

        if (expiration.isBefore(issuedAt)) {
            issuedAt = expiration.minusSeconds(900);
        }

        JWTClaimsSet claims =
                new JWTClaimsSet.Builder(originalClaims)
                        .issuer(issuer)
                        .audience(audience)
                        .issueTime(Date.from(issuedAt))
                        .expirationTime(
                                Date.from(expiration)
                        )
                        .jwtID(UUID.randomUUID().toString())
                        .build();

        SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256)
                        .keyID("aero-test-key")
                        .type(JOSEObjectType.JWT)
                        .build(),
                claims
        );

        jwt.sign(
                new RSASSASigner(
                        (RSAPrivateKey)
                                signingKey.getPrivate()
                )
        );

        return jwt.serialize();
    }

    // ==========================================
    // Registration tests
    // ==========================================

    @Test
    void shouldRegisterUser() throws Exception {

        String email = randomEmail();

        HttpResponse<String> response = post(
                "/api/v1/auth/register",
                Map.of(
                        "name", "Test Customer",
                        "email", email,
                        "password", PASSWORD
                )
        );

        assertEquals(201, response.statusCode());

        JsonNode body = json(response);

        assertEquals(email, body.get("email").asText());
        assertEquals("USER", body.get("role").asText());

        assertFalse(body.has("password"));
        assertFalse(body.has("passwordHash"));
    }

    @Test
    void shouldRejectDuplicateEmail() throws Exception {

        String email = randomEmail();

        register(email);

        HttpResponse<String> response = post(
                "/api/v1/auth/register",
                Map.of(
                        "name", "Another Customer",
                        "email", email,
                        "password", PASSWORD
                )
        );

        assertEquals(409, response.statusCode());
    }

    @Test
    void shouldRejectInvalidEmail() throws Exception {

        HttpResponse<String> response = post(
                "/api/v1/auth/register",
                Map.of(
                        "name", "Test Customer",
                        "email", "invalid-email",
                        "password", PASSWORD
                )
        );

        assertEquals(400, response.statusCode());
    }

    @Test
    void shouldRejectMissingName() throws Exception {

        HttpResponse<String> response = post(
                "/api/v1/auth/register",
                Map.of(
                        "email", randomEmail(),
                        "password", PASSWORD
                )
        );

        assertEquals(400, response.statusCode());
    }

    @Test
    void shouldRejectWeakPassword() throws Exception {

        HttpResponse<String> response = post(
                "/api/v1/auth/register",
                Map.of(
                        "name", "Test Customer",
                        "email", randomEmail(),
                        "password", "123"
                )
        );

        assertEquals(400, response.statusCode());
    }

    // ==========================================
    // Login tests
    // ==========================================

    @Test
    void shouldLoginSuccessfully() throws Exception {

        JsonNode body = createAuthenticatedUser();

        assertFalse(
                body.get("accessToken").asText().isBlank()
        );

        assertFalse(
                body.get("refreshToken").asText().isBlank()
        );

        assertEquals(
                "Bearer",
                body.get("tokenType").asText()
        );

        assertEquals(
                900,
                body.get("expiresIn").asInt()
        );
    }

    @Test
    void shouldRejectWrongPassword() throws Exception {

        String email = randomEmail();

        register(email);

        HttpResponse<String> response = post(
                "/api/v1/auth/login",
                Map.of(
                        "email", email,
                        "password", "WrongPassword123!"
                )
        );

        assertEquals(401, response.statusCode());
    }

    @Test
    void shouldRejectUnknownUser() throws Exception {

        HttpResponse<String> response = post(
                "/api/v1/auth/login",
                Map.of(
                        "email", randomEmail(),
                        "password", PASSWORD
                )
        );

        assertEquals(401, response.statusCode());
    }

    // ==========================================
    // JWT security tests
    // ==========================================

    @Test
    void shouldAcceptValidAccessToken() throws Exception {

        JsonNode tokens = createAuthenticatedUser();

        HttpResponse<String> response = get(
                "/api/v1/auth/me",
                tokens.get("accessToken").asText()
        );

        assertEquals(200, response.statusCode());

        assertEquals(
                "USER",
                json(response).get("role").asText()
        );
    }

    @Test
    void shouldRejectMissingToken() throws Exception {

        assertEquals(
                401,
                get("/api/v1/auth/me", null)
                        .statusCode()
        );
    }

    @Test
    void shouldRejectMalformedToken() throws Exception {

        assertEquals(
                401,
                get(
                        "/api/v1/auth/me",
                        "invalid-token"
                ).statusCode()
        );
    }

    @Test
    void shouldRejectTamperedSignature() throws Exception {

        String token = createAuthenticatedUser()
                .get("accessToken")
                .asText();

        String[] parts = token.split("\\.");

        byte[] signature = Base64.getUrlDecoder()
                .decode(parts[2]);

        signature[0] ^= 1;

        String modifiedSignature =
                Base64.getUrlEncoder()
                        .withoutPadding()
                        .encodeToString(signature);

        String tamperedToken =
                parts[0] + "."
                        + parts[1] + "."
                        + modifiedSignature;

        assertEquals(
                401,
                get(
                        "/api/v1/auth/me",
                        tamperedToken
                ).statusCode()
        );
    }

    @Test
    void shouldRejectExpiredToken() throws Exception {

        JsonNode tokens = createAuthenticatedUser();

        String expiredToken = createSignedToken(
                tokens,
                ISSUER,
                AUDIENCE,
                Instant.now().minusSeconds(300),
                KEY_PAIR
        );

        assertEquals(
                401,
                get(
                        "/api/v1/auth/me",
                        expiredToken
                ).statusCode()
        );
    }

    @Test
    void shouldRejectWrongIssuer() throws Exception {

        String token = createSignedToken(
                createAuthenticatedUser(),
                "untrusted-issuer",
                AUDIENCE,
                Instant.now().plusSeconds(900),
                KEY_PAIR
        );

        assertEquals(
                401,
                get("/api/v1/auth/me", token)
                        .statusCode()
        );
    }

    @Test
    void shouldRejectWrongAudience() throws Exception {

        String token = createSignedToken(
                createAuthenticatedUser(),
                ISSUER,
                "different-api",
                Instant.now().plusSeconds(900),
                KEY_PAIR
        );

        assertEquals(
                401,
                get("/api/v1/auth/me", token)
                        .statusCode()
        );
    }

    @Test
    void shouldRejectWrongSigningKey() throws Exception {

        String token = createSignedToken(
                createAuthenticatedUser(),
                ISSUER,
                AUDIENCE,
                Instant.now().plusSeconds(900),
                generateKeyPair()
        );

        assertEquals(
                401,
                get("/api/v1/auth/me", token)
                        .statusCode()
        );
    }

    // ==========================================
    // Refresh token tests
    // ==========================================

    @Test
    void shouldRotateRefreshToken() throws Exception {

        JsonNode tokens = createAuthenticatedUser();

        String oldRefreshToken =
                tokens.get("refreshToken").asText();

        HttpResponse<String> response =
                refresh(oldRefreshToken);

        assertEquals(200, response.statusCode());

        JsonNode newTokens = json(response);

        assertNotEquals(
                oldRefreshToken,
                newTokens.get("refreshToken").asText()
        );

        assertNotEquals(
                tokens.get("accessToken").asText(),
                newTokens.get("accessToken").asText()
        );

        assertEquals(
                200,
                get(
                        "/api/v1/auth/me",
                        newTokens.get("accessToken").asText()
                ).statusCode()
        );
    }

    @Test
    void shouldRejectReusedRefreshToken() throws Exception {

        String token = createAuthenticatedUser()
                .get("refreshToken")
                .asText();

        assertEquals(200, refresh(token).statusCode());

        assertEquals(401, refresh(token).statusCode());
    }

    @Test
    void shouldRejectInvalidRefreshToken() throws Exception {

        String invalidToken = Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(new byte[32]);

        assertEquals(
                401,
                refresh(invalidToken).statusCode()
        );
    }

    @Test
    void shouldAllowOnlyOneConcurrentRefresh()
            throws Exception {

        String token = createAuthenticatedUser()
                .get("refreshToken")
                .asText();

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try (var executor =
                     Executors.newFixedThreadPool(2)) {

            var task = (java.util.concurrent.Callable<Integer>)
                    () -> {

                        ready.countDown();

                        if (!start.await(
                                10,
                                TimeUnit.SECONDS
                        )) {
                            throw new IllegalStateException(
                                    "Start signal timed out"
                            );
                        }

                        return refresh(token).statusCode();
                    };

            var first = executor.submit(task);
            var second = executor.submit(task);

            try {
                assertTrue(
                        ready.await(
                                10,
                                TimeUnit.SECONDS
                        )
                );
            } finally {
                start.countDown();
            }

            int firstStatus =
                    first.get(40, TimeUnit.SECONDS);

            int secondStatus =
                    second.get(40, TimeUnit.SECONDS);

            List<Integer> statuses =
                    List.of(firstStatus, secondStatus);

            assertEquals(
                    1,
                    statuses.stream()
                            .filter(s -> s == 200)
                            .count()
            );

            assertEquals(
                    1,
                    statuses.stream()
                            .filter(s -> s == 401)
                            .count()
            );
        }
    }

    // ==========================================
    // Logout tests
    // ==========================================

    @Test
    void shouldLogoutSuccessfully() throws Exception {

        String token = createAuthenticatedUser()
                .get("refreshToken")
                .asText();

        assertEquals(204, logout(token).statusCode());
    }

    @Test
    void shouldRejectRefreshAfterLogout() throws Exception {

        String token = createAuthenticatedUser()
                .get("refreshToken")
                .asText();

        assertEquals(204, logout(token).statusCode());

        assertEquals(401, refresh(token).statusCode());
    }

    // ==========================================
    // JWKS tests
    // ==========================================

    @Test
    void shouldExposePublicJwks() throws Exception {

        HttpResponse<String> response = get(
                "/.well-known/jwks.json",
                null
        );

        assertEquals(200, response.statusCode());

        JsonNode key = json(response)
                .get("keys")
                .get(0);

        assertEquals("RSA", key.get("kty").asText());
        assertEquals("RS256", key.get("alg").asText());

        assertEquals(
                "aero-test-key",
                key.get("kid").asText()
        );

        assertTrue(key.has("n"));
        assertTrue(key.has("e"));
    }

    @Test
    void shouldNeverExposePrivateKeyParameters()
            throws Exception {

        JsonNode keys = json(
                get("/.well-known/jwks.json", null)
        ).get("keys");

        assertTrue(keys.size() > 0);

        for (JsonNode key : keys) {

            for (String parameter : List.of(
                    "d", "p", "q",
                    "dp", "dq", "qi", "oth"
            )) {
                assertFalse(
                        key.has(parameter),
                        "Private parameter exposed: "
                                + parameter
                );
            }
        }
    }
}
