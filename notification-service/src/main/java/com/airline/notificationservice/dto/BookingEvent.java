package com.airline.notificationservice.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record BookingEvent(

        UUID eventId,

        String eventType,

        Integer schemaVersion,

        UUID bookingId,

        Long userId,

        Long flightId,

        Integer seatCount,

        BigDecimal totalPrice,

        OffsetDateTime occurredAt

) {
}