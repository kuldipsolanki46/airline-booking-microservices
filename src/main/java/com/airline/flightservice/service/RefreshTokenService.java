package com.airline.flightservice.service;

import com.airline.flightservice.dto.auth.AuthResponse;
import com.airline.flightservice.entity.RefreshToken;
import com.airline.flightservice.entity.User;
import com.airline.flightservice.repository.RefreshTokenRepository;
import com.airline.flightservice.security.JwtService;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;

import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;

@Service
public class RefreshTokenService {

    private final RefreshTokenRepository repository;
    private final JwtService jwtService;
    private final long expiration;

    private final SecureRandom secureRandom =
            new SecureRandom();

    public RefreshTokenService(
            RefreshTokenRepository repository,
            JwtService jwtService,
            @Value("${app.jwt.refresh-token-expiration}")
            long expiration) {

        this.repository = repository;
        this.jwtService = jwtService;
        this.expiration = expiration;
    }

    @Transactional
    public AuthResponse issueTokens(User user) {

        byte[] randomBytes = new byte[32];

        secureRandom.nextBytes(randomBytes);

        String rawToken = Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(randomBytes);

        Instant now = Instant.now();

        RefreshToken refreshToken = RefreshToken.builder()
                .tokenHash(hash(rawToken))
                .user(user)
                .createdAt(now)
                .expiresAt(now.plusSeconds(expiration))
                .build();

        repository.save(refreshToken);

        return new AuthResponse(
                jwtService.generateAccessToken(user),
                rawToken,
                "Bearer",
                jwtService.getExpiration()
        );
    }

    @Transactional
    public AuthResponse refresh(String rawToken) {

        RefreshToken existing = repository
                .findByTokenHashForUpdate(hash(rawToken))
                .orElseThrow(this::invalidToken);

        if (existing.isExpired()
                || existing.isRevoked()
                || !existing.getUser().isEnabled()) {

            throw invalidToken();
        }

        existing.setRevokedAt(Instant.now());

        return issueTokens(existing.getUser());
    }

    @Transactional
    public void revoke(String rawToken) {

        repository.findByTokenHashForUpdate(hash(rawToken))
                .ifPresent(token -> {

                    if (!token.isRevoked()) {
                        token.setRevokedAt(Instant.now());
                    }
                });
    }

    private String hash(String rawToken) {

        try {
            MessageDigest digest =
                    MessageDigest.getInstance("SHA-256");

            byte[] hash = digest.digest(
                    rawToken.getBytes(StandardCharsets.UTF_8)
            );

            return HexFormat.of().formatHex(hash);

        } catch (NoSuchAlgorithmException ex) {

            throw new IllegalStateException(
                    "SHA-256 unavailable", ex
            );
        }
    }

    private ResponseStatusException invalidToken() {

        return new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "Invalid or expired refresh token"
        );
    }
}