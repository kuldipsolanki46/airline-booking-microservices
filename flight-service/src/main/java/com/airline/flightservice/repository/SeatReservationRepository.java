package com.airline.flightservice.repository;

import com.airline.flightservice.entity.SeatReservation;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface SeatReservationRepository
        extends JpaRepository<SeatReservation, Long> {

    Optional<SeatReservation> findByBookingId(UUID bookingId);

    boolean existsByFlightId(Long flightId);
}