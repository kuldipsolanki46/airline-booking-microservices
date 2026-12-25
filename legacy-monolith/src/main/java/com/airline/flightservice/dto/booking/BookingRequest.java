package com.airline.flightservice.dto.booking;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Max;

public record BookingRequest(

        @NotNull(message = "Flight ID is required")
        @Positive(message = "Flight ID must be positive")
        Long flightId,

        @NotNull(message = "Seat count is required")
        @Positive(message = "Seat count must be positive")
        @Max(
                value = 9,
                message = "Maximum 9 seats per booking"
        )
        Integer seatCount

) {}