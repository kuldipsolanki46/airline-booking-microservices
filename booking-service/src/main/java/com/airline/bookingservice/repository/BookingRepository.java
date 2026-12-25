package com.airline.bookingservice.repository;

import com.airline.bookingservice.entity.Booking;

import com.airline.bookingservice.entity.BookingStatus;
import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BookingRepository
        extends JpaRepository<Booking, UUID> {

    Optional<Booking> findByUserIdAndIdempotencyKey(
            Long userId,
            UUID idempotencyKey
    );

    Optional<Booking> findByIdAndUserId(
            UUID id,
            Long userId
    );

    Page<Booking> findAllByUserId(
            Long userId,
            Pageable pageable
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT b FROM Booking b
            WHERE b.id = :id
            AND b.userId = :userId
            """)
    Optional<Booking> findByIdForUpdate(

            @Param("id") UUID id,

            @Param("userId") Long userId
    );

    @Modifying
    @Query(value = """
            INSERT INTO bookings (
                id,
                user_id,
                flight_id,
                seat_count,
                idempotency_key,
                status,
                created_at,
                updated_at
            )
            VALUES (
                :id,
                :userId,
                :flightId,
                :seatCount,
                :idempotencyKey,
                'PENDING',
                CURRENT_TIMESTAMP,
                CURRENT_TIMESTAMP
            )
            ON CONFLICT (user_id, idempotency_key)
            DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(

            @Param("id") UUID id,

            @Param("userId") Long userId,

            @Param("flightId") Long flightId,

            @Param("seatCount") int seatCount,

            @Param("idempotencyKey") UUID idempotencyKey
    );

    List<Booking> findTop20ByStatusInOrderByUpdatedAtAsc(
            Collection<BookingStatus> statuses
    );
}