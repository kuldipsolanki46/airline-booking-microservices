package com.airline.flightservice.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record SeatReservationRequest(

        @NotNull
        @Min(1)
        Integer seatCount

) {
}