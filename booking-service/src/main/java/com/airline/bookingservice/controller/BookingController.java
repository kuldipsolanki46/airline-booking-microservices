package com.airline.bookingservice.controller;

import com.airline.bookingservice.dto.BookingRequest;
import com.airline.bookingservice.dto.BookingResponse;

import com.airline.bookingservice.entity.BookingStatus;

import com.airline.bookingservice.service.BookingIntentService;
import com.airline.bookingservice.service.BookingWorkflowService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import org.springframework.data.web.PageableDefault;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import org.springframework.security.core.annotation.AuthenticationPrincipal;

import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.web.bind.annotation.*;

import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/bookings")
@RequiredArgsConstructor
public class BookingController {

    private final BookingIntentService intentService;

    private final BookingWorkflowService workflowService;

    @PostMapping
    public ResponseEntity<BookingResponse> createBooking(

            @AuthenticationPrincipal Jwt jwt,

            @RequestHeader("Idempotency-Key")
            UUID idempotencyKey,

            @Valid
            @RequestBody BookingRequest request

    ) {

        Long userId = extractUserId(jwt);

        UUID bookingId = intentService.createOrGetBooking(

                userId,
                idempotencyKey,
                request
        );

        BookingResponse response =
                workflowService.processBooking(
                        bookingId,
                        userId
                );

        if (response.status() == BookingStatus.PENDING) {

            return ResponseEntity
                    .accepted()
                    .body(response);
        }

        if (response.status() == BookingStatus.REJECTED) {

            return ResponseEntity
                    .status(HttpStatus.CONFLICT)
                    .body(response);
        }

        return ResponseEntity.ok(response);
    }

    @GetMapping("/{bookingId}")
    public BookingResponse getBooking(

            @AuthenticationPrincipal Jwt jwt,

            @PathVariable UUID bookingId

    ) {

        return workflowService.getBooking(

                bookingId,

                extractUserId(jwt)
        );
    }

    @GetMapping
    public Page<BookingResponse> getMyBookings(

            @AuthenticationPrincipal Jwt jwt,

            @PageableDefault(
                    size = 10,
                    sort = "createdAt",
                    direction = Sort.Direction.DESC
            )
            Pageable pageable

    ) {

        return workflowService.getMyBookings(

                extractUserId(jwt),

                pageable
        );
    }

    private Long extractUserId(Jwt jwt) {

        Object claim = jwt == null
                ? null
                : jwt.getClaim("userId");

        if (!(claim instanceof Number number)
                || number.longValue() <= 0) {

            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Valid user identity is required"
            );
        }

        return number.longValue();
    }
}