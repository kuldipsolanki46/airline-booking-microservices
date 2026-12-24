package com.airline.bookingservice.dto;

import com.airline.bookingservice.entity.Booking;
import com.airline.bookingservice.entity.BookingStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record BookingResponse(

        UUID id,
        Long flightId,
        int seatCount,
        BigDecimal unitPrice,
        BigDecimal totalPrice,
        BookingStatus status,
        String failureReason,
        Instant createdAt,
        Instant updatedAt

) {

    public static BookingResponse from(Booking booking) {

        return new BookingResponse(

                booking.getId(),
                booking.getFlightId(),
                booking.getSeatCount(),
                booking.getUnitPrice(),
                booking.getTotalPrice(),
                booking.getStatus(),
                booking.getFailureReason(),
                booking.getCreatedAt(),
                booking.getUpdatedAt()
        );
    }
}