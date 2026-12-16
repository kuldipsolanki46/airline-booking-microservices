package com.airline.flightservice.dto.booking;

public record BookingResult(

        com.airline.flightservice.dto.booking.BookingResponse booking,

        boolean created

) {}