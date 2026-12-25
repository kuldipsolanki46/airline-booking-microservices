package com.airline.flightservice.dto;

import com.airline.flightservice.entity.ReservationStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record SeatReservationResponse(

        UUID bookingId,
        Long flightId,
        int seatCount,
        BigDecimal unitPrice,
        BigDecimal totalPrice,
        ReservationStatus status,
        Instant createdAt,
        Instant releasedAt

) {
}