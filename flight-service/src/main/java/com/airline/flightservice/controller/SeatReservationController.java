package com.airline.flightservice.controller;

import com.airline.flightservice.dto.SeatReservationRequest;
import com.airline.flightservice.dto.SeatReservationResponse;

import com.airline.flightservice.service.SeatReservationService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/internal/v1/flights/{flightId}/reservations")
@RequiredArgsConstructor
public class SeatReservationController {

    private final SeatReservationService reservationService;

    @PutMapping("/{bookingId}")
    public SeatReservationResponse reserveSeats(

            @PathVariable Long flightId,
            @PathVariable UUID bookingId,

            @Valid
            @RequestBody SeatReservationRequest request) {

        return reservationService.reserveSeats(
                flightId,
                bookingId,
                request
        );
    }

    @DeleteMapping("/{bookingId}")
    public SeatReservationResponse releaseSeats(

            @PathVariable Long flightId,
            @PathVariable UUID bookingId) {

        return reservationService.releaseSeats(
                flightId,
                bookingId
        );
    }

    @GetMapping("/{bookingId}")
    public SeatReservationResponse getReservation(

            @PathVariable Long flightId,
            @PathVariable UUID bookingId) {

        return reservationService.getReservation(
                flightId,
                bookingId
        );
    }
}