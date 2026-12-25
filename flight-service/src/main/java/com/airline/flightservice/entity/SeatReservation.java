package com.airline.flightservice.entity;

import jakarta.persistence.*;

import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "seat_reservations")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SeatReservation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(
            name = "booking_id",
            nullable = false,
            unique = true,
            updatable = false
    )
    private UUID bookingId;

    @Column(
            name = "flight_id",
            nullable = false,
            updatable = false
    )
    private Long flightId;

    @Column(
            name = "seat_count",
            nullable = false,
            updatable = false
    )
    private int seatCount;

    @Column(
            name = "unit_price",
            nullable = false,
            precision = 19,
            scale = 2,
            updatable = false
    )
    private BigDecimal unitPrice;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ReservationStatus status;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    private Instant releasedAt;
}