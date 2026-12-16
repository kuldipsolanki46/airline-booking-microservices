package com.airline.flightservice.repository;

import com.airline.flightservice.entity.Booking;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.List;

public interface BookingRepository
        extends JpaRepository<Booking, Long> {

    @EntityGraph(attributePaths = {"flight"})
    Page<Booking> findByUser_Id(
            Long userId,
            Pageable pageable
    );

    @EntityGraph(attributePaths = {"flight"})
    Optional<Booking> findByIdAndUser_Id(
            Long bookingId,
            Long userId
    );

    Optional<Booking> findByUser_IdAndIdempotencyKey(
            Long userId,
            String idempotencyKey
    );

    boolean existsByFlight_Id(Long flightId);

    List<Booking> findByFlight_Id(Long flightId);

    @Override
    @EntityGraph(attributePaths = {"flight"})
    Page<Booking> findAll(Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT b FROM Booking b
        WHERE b.id = :bookingId
        AND b.user.id = :userId
        """)
    Optional<Booking> findByIdAndUserIdForUpdate(
            @Param("bookingId") Long bookingId,
            @Param("userId") Long userId
    );
}