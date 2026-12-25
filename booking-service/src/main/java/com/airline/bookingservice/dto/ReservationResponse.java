package com.airline.bookingservice.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record ReservationResponse(

        UUID bookingId,
        Long flightId,
        int seatCount,
        BigDecimal unitPrice,
        BigDecimal totalPrice,
        String status,
        Instant createdAt,
        Instant releasedAt

) {
}