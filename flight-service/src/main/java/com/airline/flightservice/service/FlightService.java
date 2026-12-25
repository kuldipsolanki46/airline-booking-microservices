package com.airline.flightservice.service;

import com.airline.flightservice.dto.FlightRequest;
import com.airline.flightservice.dto.FlightResponse;
import com.airline.flightservice.entity.Flight;
import com.airline.flightservice.exception.DuplicateFlightException;
import com.airline.flightservice.exception.FlightNotFoundException;
import com.airline.flightservice.repository.FlightRepository;
import com.airline.flightservice.cache.FlightCache;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

import com.airline.flightservice.repository.SeatReservationRepository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Service;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Service
public class FlightService {

    private final FlightRepository flightRepository;

    private final FlightCache flightCache;

    private final SeatReservationRepository reservationRepository;

    public FlightService(
            FlightRepository flightRepository,
            SeatReservationRepository reservationRepository,
            FlightCache flightCache) {

        this.flightRepository = flightRepository;
        this.reservationRepository = reservationRepository;
        this.flightCache = flightCache;
    }

    // ==================== NORMALIZATION ====================

    private String normalizeLocation(String location) {
        return location.trim().toLowerCase(Locale.ROOT);
    }

    private String normalizeFlightNumber(String flightNumber) {
        return flightNumber.trim().toUpperCase(Locale.ROOT);
    }

    // ==================== ENTITY MAPPING ====================

    private Flight flightBuild(FlightRequest flightRequest) {

        return Flight.builder()
                .flightNumber(
                        normalizeFlightNumber(
                                flightRequest.getFlightNumber()
                        )
                )
                .source(normalizeLocation(flightRequest.getSource()))
                .destination(
                        normalizeLocation(flightRequest.getDestination())
                )
                .departure(flightRequest.getDeparture())
                .arrival(flightRequest.getArrival())
                .totalSeats(flightRequest.getTotalSeats())
                .price(flightRequest.getPrice())
                .build();
    }

    // ==================== RESPONSE MAPPING ====================

    private FlightResponse responseBuild(Flight flight) {

        return FlightResponse.builder()
                .id(flight.getId())
                .flightNumber(flight.getFlightNumber())
                .source(flight.getSource())
                .destination(flight.getDestination())
                .departure(flight.getDeparture())
                .arrival(flight.getArrival())
                .totalSeats(flight.getTotalSeats())
                .availableSeats(flight.getAvailableSeats())
                .price(flight.getPrice())
                .createdAt(flight.getCreatedAt())
                .updatedAt(flight.getUpdatedAt())
                .build();
    }

    // ==================== VALIDATION ====================

    private void validateFlightRequest(FlightRequest request) {

        if (!request.getDeparture().isBefore(request.getArrival())) {

            throw new IllegalArgumentException(
                    "Departure must be before arrival"
            );
        }

        if (normalizeLocation(request.getSource())
                .equals(normalizeLocation(request.getDestination()))) {

            throw new IllegalArgumentException(
                    "Source and destination cannot be the same"
            );
        }
    }

    // ==================== GET ALL FLIGHTS ====================

    @Transactional(readOnly = true)
    public Page<FlightResponse> getAllFlights(Pageable pageable) {

        return flightRepository.findAll(pageable)
                .map(this::responseBuild);
    }

    // ==================== GET FLIGHT BY ID ====================

    @Transactional(readOnly = true)
    public FlightResponse getFlightById(Long id) {

        return flightCache.get(id)
                .orElseGet(() -> {
                    // If the flight is not in the cache, fetch it from the database.
                    Flight flight = flightRepository
                            .findById(id)
                            .orElseThrow(() ->
                                    new FlightNotFoundException(id)
                            );

                    FlightResponse response =
                            responseBuild(flight);

                    flightCache.put(id, response);

                    return response;
                });
    }

    // ==================== CREATE FLIGHT ====================

    @Transactional
    public FlightResponse createFlight(FlightRequest flightRequest) {

        validateFlightRequest(flightRequest);

        String flightNumber = normalizeFlightNumber(
                flightRequest.getFlightNumber()
        );

        if (flightRepository.existsByFlightNumber(flightNumber)) {

            throw new DuplicateFlightException(flightNumber);
        }

        Flight flight = flightBuild(flightRequest);

        // Initially, all seats are available.
        flight.setAvailableSeats(flight.getTotalSeats());

        return responseBuild(flightRepository.save(flight));
    }

    // ==================== UPDATE FLIGHT ====================

    @Transactional
    public FlightResponse updateFlight(
            Long id,
            FlightRequest flightRequest
    ) {

        validateFlightRequest(flightRequest);

        // Acquire a pessimistic write lock.
        // Prevent concurrent booking and inventory updates.
        Flight existingFlight = flightRepository.findByIdForUpdate(id)
                .orElseThrow(
                        () -> new FlightNotFoundException(id)
                );

        // Normalize request values once.
        String flightNumber = normalizeFlightNumber(
                flightRequest.getFlightNumber()
        );

        String source = normalizeLocation(
                flightRequest.getSource()
        );

        String destination = normalizeLocation(
                flightRequest.getDestination()
        );

        // Check whether another flight uses this flight number.
        if (flightRepository.existsByFlightNumberAndIdNot(
                flightNumber, id
        )) {

            throw new DuplicateFlightException(flightNumber);
        }

        // Calculate the number of currently booked seats.
        int bookedSeats = existingFlight.getTotalSeats()
                - existingFlight.getAvailableSeats();

        // Capacity cannot be reduced below active booked seats.
        if (flightRequest.getTotalSeats() < bookedSeats) {

            throw new IllegalArgumentException(
                    "Total seats cannot be less than booked seats"
            );
        }

        // Detect route changes.
        boolean routeChanged =
                !Objects.equals(existingFlight.getSource(), source)
                        || !Objects.equals(
                        existingFlight.getDestination(),
                        destination
                );

        // Detect schedule changes.
        boolean scheduleChanged =
                !Objects.equals(
                        existingFlight.getDeparture(),
                        flightRequest.getDeparture()
                )
                        || !Objects.equals(
                        existingFlight.getArrival(),
                        flightRequest.getArrival()
                );

        boolean flightNumberChanged =
                !Objects.equals(
                        existingFlight.getFlightNumber(),
                        flightNumber
                );

        // Protect flight history even if all bookings
        // have already been cancelled.
        //
        // Short-circuit evaluation avoids a database query
        // when neither route nor schedule is changing.
        if (routeChanged || scheduleChanged) {

            if (bookedSeats > 0
                    || reservationRepository.existsByFlightId(id)) {

                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Cannot change route or schedule when reservation history exists"
                );
            }
        }

        // All validations passed. Update the managed entity.
        existingFlight.setFlightNumber(flightNumber);
        existingFlight.setSource(source);
        existingFlight.setDestination(destination);
        existingFlight.setDeparture(flightRequest.getDeparture());
        existingFlight.setArrival(flightRequest.getArrival());
        existingFlight.setTotalSeats(flightRequest.getTotalSeats());

        // Preserve the number of currently booked seats.
        existingFlight.setAvailableSeats(
                flightRequest.getTotalSeats() - bookedSeats
        );

        existingFlight.setPrice(flightRequest.getPrice());

        // Hibernate dirty checking automatically detects
        // changes to the managed entity.
        //
        // Explicit flush executes pending SQL updates and
        // updates @UpdateTimestamp before response mapping.
        flightRepository.flush();

        flightCache.evictAfterCommit(id);

        return responseBuild(existingFlight);
    }

    // ==================== DELETE FLIGHT ====================

    @Transactional
    public void deleteFlight(Long id) {

        Flight flight = flightRepository
                .findByIdForUpdate(id)
                .orElseThrow(
                        () -> new FlightNotFoundException(id)
                );

        if (flight.getAvailableSeats() != flight.getTotalSeats()
                || reservationRepository.existsByFlightId(id)) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Cannot delete a flight with reservation history"
            );
        }

        flightRepository.delete(flight);

        flightCache.evictAfterCommit(id);

        flightRepository.flush();
    }

    // ==================== SEARCH BY ROUTE ====================

    @Transactional(readOnly = true)
    public List<FlightResponse> searchFlights(
            String source,
            String destination
    ) {

        return flightRepository.findBySourceAndDestination(
                        normalizeLocation(source),
                        normalizeLocation(destination)
                )
                .stream()
                .map(this::responseBuild)
                .toList();
    }

    // ==================== SEARCH BY AVAILABLE SEATS ====================

    @Transactional(readOnly = true)
    public List<FlightResponse> searchFlightsByAvailableSeats(
            int availableSeats
    ) {

        return flightRepository
                .findByAvailableSeatsGreaterThanEqual(availableSeats)
                .stream()
                .map(this::responseBuild)
                .toList();
    }

    // ==================== GET AVAILABLE SEATS ====================

    @Transactional(readOnly = true)
    public int getAvailableSeats(Long id) {

        Flight flight = flightRepository.findById(id)
                .orElseThrow(
                        () -> new FlightNotFoundException(id)
                );

        return flight.getAvailableSeats();
    }
}
