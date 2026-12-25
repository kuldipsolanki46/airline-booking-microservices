package com.airline.bookingservice.dto;

import java.util.UUID;

public record OutboxMessage(

        UUID eventId,

        UUID bookingId,

        String payload

) {
}