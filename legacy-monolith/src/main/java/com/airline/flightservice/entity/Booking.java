package com.airline.flightservice.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(
        name = "bookings",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_booking_user_idempotency",
                        columnNames = {"user_id", "idempotency_key"}
                )
        }
)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Booking {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "user_id",
            nullable = false,
            updatable = false
    )
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "flight_id",
            nullable = false,
            updatable = false
    )
    private Flight flight;

    @Column(
            name = "seat_count",
            nullable = false,
            updatable = false
    )
    private Integer seatCount;

    @Column(
            name = "unit_price",
            nullable = false,
            precision = 10,
            scale = 2,
            updatable = false
    )
    private BigDecimal unitPrice;

    @Column(
            name = "total_price",
            nullable = false,
            precision = 20,
            scale = 2,
            updatable = false
    )
    private BigDecimal totalPrice;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private BookingStatus status;

    @Column(
            name = "idempotency_key",
            nullable = false,
            length = 100,
            updatable = false
    )
    private String idempotencyKey;

    @CreationTimestamp
    @Column(
            name = "created_at",
            nullable = false,
            updatable = false
    )
    private Instant createdAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;
}