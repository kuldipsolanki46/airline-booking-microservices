package com.airline.flightservice.controller;

import com.airline.flightservice.dto.booking.BookingRequest;
import com.airline.flightservice.dto.booking.BookingResponse;
import com.airline.flightservice.dto.booking.BookingResult;

import com.airline.flightservice.security.CurrentUser;
import com.airline.flightservice.service.BookingService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import org.springframework.http.ResponseEntity;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

import org.springframework.web.bind.annotation.*;

import java.net.URI;

@RestController
@RequestMapping("/api/v1/bookings")
@RequiredArgsConstructor
public class BookingController {

    private final BookingService bookingService;

    @PostMapping
    public ResponseEntity<BookingResponse> createBooking(

            @AuthenticationPrincipal Jwt jwt,

            @RequestHeader("Idempotency-Key")
            String idempotencyKey,

            @Valid @RequestBody
            BookingRequest request
    ) {

        Long userId = CurrentUser.getId(jwt);

        BookingResult result =
                bookingService.createBooking(
                        userId,
                        request,
                        idempotencyKey
                );

        if (result.created()) {

            URI location = URI.create(
                    "/api/v1/bookings/"
                            + result.booking().id()
            );

            return ResponseEntity
                    .created(location)
                    .body(result.booking());
        }

        return ResponseEntity.ok(result.booking());
    }

    @GetMapping
    public ResponseEntity<Page<BookingResponse>>
    getMyBookings(

            @AuthenticationPrincipal Jwt jwt,

            @RequestParam(defaultValue = "0")
            @Min(0) int page,

            @RequestParam(defaultValue = "10")
            @Min(1) @Max(100) int size
    ) {

        Long userId = CurrentUser.getId(jwt);

        PageRequest pageable = PageRequest.of(
                page,
                size,
                Sort.by(
                        Sort.Order.desc("createdAt"),
                        Sort.Order.desc("id")
                )
        );

        return ResponseEntity.ok(
                bookingService.getUserBookings(
                        userId,
                        pageable
                )
        );
    }

    @GetMapping("/{bookingId}")
    public ResponseEntity<BookingResponse> getBooking(

            @AuthenticationPrincipal Jwt jwt,

            @PathVariable @Positive Long bookingId
    ) {

        return ResponseEntity.ok(
                bookingService.getBooking(
                        CurrentUser.getId(jwt),
                        bookingId
                )
        );
    }

    @PostMapping("/{bookingId}/cancel")
    public ResponseEntity<BookingResponse> cancelBooking(

            @AuthenticationPrincipal Jwt jwt,

            @PathVariable @Positive Long bookingId
    ) {

        return ResponseEntity.ok(
                bookingService.cancelBooking(
                        CurrentUser.getId(jwt),
                        bookingId
                )
        );
    }
}