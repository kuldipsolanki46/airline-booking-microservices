package com.airline.bookingservice.controller;

import com.airline.bookingservice.dto.BookingResponse;
import com.airline.bookingservice.entity.BookingStatus;
import com.airline.bookingservice.service.BookingCancellationService;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/bookings")
@RequiredArgsConstructor
public class BookingCancellationController {

    private final BookingCancellationService cancellationService;

    @DeleteMapping("/{bookingId}")
    public ResponseEntity<BookingResponse> cancelBooking(
            @PathVariable UUID bookingId,
            @AuthenticationPrincipal Jwt jwt) {

        Long userId = extractUserId(jwt);

        // Transaction 1:
        // Persist the cancellation intent.

        cancellationService.requestCancellation(
                bookingId,
                userId
        );

        // Transaction 2:
        // Attempt to release seats.

        BookingResponse response =
                cancellationService.processCancellation(
                        bookingId,
                        userId
                );

        if (response.status()
                == BookingStatus.CANCELLED) {

            return ResponseEntity.ok(response);
        }

        return ResponseEntity.accepted().body(response);
    }

    private Long extractUserId(Jwt jwt) {

        Object claim = jwt.getClaim("userId");

        if (!(claim instanceof Number userId)
                || userId.longValue() <= 0) {

            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Invalid user identity"
            );
        }

        return userId.longValue();
    }
}