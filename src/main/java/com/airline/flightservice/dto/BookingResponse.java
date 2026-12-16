package com.airline.flightservice.dto.booking;

import com.airline.flightservice.entity.BookingStatus;

import java.math.BigDecimal;
import java.time.Instant;

public record BookingResponse(

        Long id,
        Long userId,
        Long flightId,
        String flightNumber,

        Integer seatCount,

        BigDecimal unitPrice,
        BigDecimal totalPrice,

        BookingStatus status,

        Instant createdAt,
        Instant cancelledAt

) {}