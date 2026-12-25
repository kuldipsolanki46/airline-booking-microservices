package com.airline.bookingservice.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record BookingRequest(

        @NotNull
        @Positive
        Long flightId,

        @NotNull
        @Min(1)
        @Max(10)
        Integer seatCount

) {
}