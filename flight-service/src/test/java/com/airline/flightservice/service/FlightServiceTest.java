package com.airline.flightservice.service;

import com.airline.flightservice.dto.FlightRequest;
import com.airline.flightservice.dto.FlightResponse;
import com.airline.flightservice.entity.Flight;
import com.airline.flightservice.exception.DuplicateFlightException;
import com.airline.flightservice.exception.FlightNotFoundException;
import com.airline.flightservice.repository.FlightRepository;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.airline.flightservice.repository.SeatReservationRepository;
import com.airline.flightservice.cache.FlightCache;

@ExtendWith(MockitoExtension.class)
class FlightServiceTest {

    private static final LocalDateTime DEPARTURE =
            LocalDateTime.now().plusDays(3).withNano(0);

    private static final LocalDateTime ARRIVAL =
            DEPARTURE.plusHours(2);

    @Mock
    private FlightRepository flightRepository;

    @Mock
    private SeatReservationRepository reservationRepository;

    @Mock
    private FlightCache flightCache;

    @InjectMocks
    private FlightService flightService;

    // ==========================
    // Test Fixtures
    // ==========================

    private FlightRequest createValidRequest() {

        return FlightRequest.builder()
                .flightNumber("AI202")
                .source("Delhi")
                .destination("Mumbai")
                .departure(DEPARTURE)
                .arrival(ARRIVAL)
                .totalSeats(100)
                .price(new BigDecimal("5000.00"))
                .build();
    }

    private Flight createExistingFlight() {

        return Flight.builder()
                .id(1L)
                .flightNumber("AI202")
                .source("delhi")
                .destination("mumbai")
                .departure(DEPARTURE)
                .arrival(ARRIVAL)
                .totalSeats(100)
                .availableSeats(70)
                .price(new BigDecimal("5000.00"))
                .build();
    }

    // ==========================
    // Create Flight
    // ==========================

    @Test
    void shouldCreateFlightSuccessfully() {

        FlightRequest request = createValidRequest();

        when(flightRepository.save(any(Flight.class)))
                .thenAnswer(invocation -> {

                    Flight flight = invocation.getArgument(0);
                    flight.setId(1L);

                    return flight;
                });

        FlightResponse response =
                flightService.createFlight(request);

        assertAll(
                () -> assertNotNull(response),
                () -> assertEquals(1L, response.getId()),
                () -> assertEquals("AI202", response.getFlightNumber()),
                () -> assertEquals(100, response.getTotalSeats()),
                () -> assertEquals(100, response.getAvailableSeats())
        );

        ArgumentCaptor<Flight> savedFlight =
                ArgumentCaptor.forClass(Flight.class);

        verify(flightRepository)
                .existsByFlightNumber("AI202");

        verify(flightRepository)
                .save(savedFlight.capture());

        assertEquals(
                "AI202",
                savedFlight.getValue().getFlightNumber()
        );

        assertEquals(
                DEPARTURE,
                savedFlight.getValue().getDeparture()
        );

        assertEquals(
                100,
                savedFlight.getValue().getAvailableSeats()
        );
    }

    @Test
    void shouldRejectDuplicateFlightNumber() {

        FlightRequest request = createValidRequest();

        when(flightRepository.existsByFlightNumber("AI202"))
                .thenReturn(true);

        assertThrows(
                DuplicateFlightException.class,
                () -> flightService.createFlight(request)
        );

        verify(flightRepository)
                .existsByFlightNumber("AI202");

        verify(flightRepository, never())
                .save(any(Flight.class));
    }

    @Test
    void shouldNormalizeFlightDetailsWhenCreatingFlight() {

        FlightRequest request = createValidRequest();

        request.setFlightNumber(" ai202 ");
        request.setSource(" Delhi ");
        request.setDestination(" Mumbai ");

        when(flightRepository.save(any(Flight.class)))
                .thenAnswer(invocation -> {

                    Flight flight = invocation.getArgument(0);
                    flight.setId(1L);

                    return flight;
                });

        FlightResponse response =
                flightService.createFlight(request);

        assertEquals("AI202", response.getFlightNumber());
        assertEquals("delhi", response.getSource());
        assertEquals("mumbai", response.getDestination());

        ArgumentCaptor<Flight> savedFlight =
                ArgumentCaptor.forClass(Flight.class);

        verify(flightRepository)
                .existsByFlightNumber("AI202");

        verify(flightRepository)
                .save(savedFlight.capture());

        assertEquals(
                "AI202",
                savedFlight.getValue().getFlightNumber()
        );

        assertEquals(
                "delhi",
                savedFlight.getValue().getSource()
        );

        assertEquals(
                "mumbai",
                savedFlight.getValue().getDestination()
        );
    }

    // ==========================
    // Validation
    // ==========================

    @Test
    void shouldRejectInvalidDepartureAndArrivalTimes() {

        FlightRequest request = createValidRequest();

        request.setArrival(DEPARTURE.minusHours(1));

        assertThrows(
                IllegalArgumentException.class,
                () -> flightService.createFlight(request)
        );

        verify(flightRepository, never())
                .save(any(Flight.class));
    }

    @Test
    void shouldRejectSameSourceAndDestination() {

        FlightRequest request = createValidRequest();

        request.setSource("Delhi");
        request.setDestination(" delhi ");

        assertThrows(
                IllegalArgumentException.class,
                () -> flightService.createFlight(request)
        );

        verify(flightRepository, never())
                .save(any(Flight.class));
    }

    // ==========================
    // Retrieve Flight
    // ==========================

    @Test
    void shouldGetFlightByIdSuccessfully() {

        Flight flight = createExistingFlight();

        when(flightRepository.findById(1L))
                .thenReturn(Optional.of(flight));

        FlightResponse response =
                flightService.getFlightById(1L);

        assertEquals(1L, response.getId());
        assertEquals("AI202", response.getFlightNumber());
        assertEquals(70, response.getAvailableSeats());

        verify(flightRepository).findById(1L);
    }

    @Test
    void shouldThrowExceptionWhenFlightDoesNotExist() {

        when(flightRepository.findById(99L))
                .thenReturn(Optional.empty());

        assertThrows(
                FlightNotFoundException.class,
                () -> flightService.getFlightById(99L)
        );

        verify(flightRepository).findById(99L);
    }

    // ==========================
    // Update Flight
    // ==========================

    @Test
    void shouldThrowExceptionWhenUpdatingMissingFlight() {

        when(flightRepository.findByIdForUpdate(99L))
                .thenReturn(Optional.empty());

        assertThrows(
                FlightNotFoundException.class,
                () -> flightService.updateFlight(
                        99L, createValidRequest()
                )
        );

        verify(flightRepository)
                .findByIdForUpdate(99L);

        verify(flightRepository, never()).flush();
    }

    @Test
    void shouldUpdateTotalSeatsAndPreserveReservedSeats() {

        Flight existingFlight = createExistingFlight();

        FlightRequest request = createValidRequest();

        request.setTotalSeats(120);

        when(flightRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(existingFlight));

        FlightResponse response =
                flightService.updateFlight(1L, request);

        assertEquals(120, response.getTotalSeats());
        assertEquals(90, response.getAvailableSeats());

        verify(flightRepository)
                .findByIdForUpdate(1L);

        verify(flightRepository).flush();
    }

    @Test
    void shouldRejectReducingTotalSeatsBelowReservedSeats() {

        Flight existingFlight = createExistingFlight();

        FlightRequest request = createValidRequest();

        request.setTotalSeats(20);

        when(flightRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(existingFlight));

        assertThrows(
                IllegalArgumentException.class,
                () -> flightService.updateFlight(1L, request)
        );

        assertEquals(100, existingFlight.getTotalSeats());
        assertEquals(70, existingFlight.getAvailableSeats());

        verify(flightRepository, never()).flush();
    }

    @Test
    void shouldRejectRouteChangeWhenSeatsAreReserved() {

        Flight existingFlight = createExistingFlight();

        FlightRequest request = createValidRequest();

        request.setSource("Bangalore");
        request.setDestination("Chennai");

        when(flightRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(existingFlight));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> flightService.updateFlight(1L, request)
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        assertEquals("delhi", existingFlight.getSource());
        assertEquals("mumbai", existingFlight.getDestination());

        verify(flightRepository, never()).flush();
    }

    @Test
    void shouldRejectScheduleChangeWhenSeatsAreReserved() {

        Flight existingFlight = createExistingFlight();

        FlightRequest request = createValidRequest();

        request.setDeparture(DEPARTURE.plusHours(1));
        request.setArrival(ARRIVAL.plusHours(1));

        when(flightRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(existingFlight));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> flightService.updateFlight(1L, request)
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        assertEquals(DEPARTURE, existingFlight.getDeparture());
        assertEquals(ARRIVAL, existingFlight.getArrival());

        verify(flightRepository, never()).flush();
    }

    @Test
    void shouldAllowRouteChangeWhenNoSeatsAreReserved() {

        Flight existingFlight = createExistingFlight();

        existingFlight.setAvailableSeats(100);

        FlightRequest request = createValidRequest();

        request.setSource("Ahmedabad");
        request.setDestination("Chennai");

        when(flightRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(existingFlight));

        FlightResponse response =
                flightService.updateFlight(1L, request);

        assertEquals("ahmedabad", response.getSource());
        assertEquals("chennai", response.getDestination());
        assertEquals(100, response.getAvailableSeats());

        verify(flightRepository).flush();
    }

    @Test
    void shouldAllowPriceChangeWhenSeatsAreReserved() {

        Flight existingFlight = createExistingFlight();

        FlightRequest request = createValidRequest();

        request.setPrice(new BigDecimal("7000.00"));

        when(flightRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(existingFlight));

        FlightResponse response =
                flightService.updateFlight(1L, request);

        assertThat(response.getPrice())
                .isEqualByComparingTo("7000.00");

        assertEquals(70, response.getAvailableSeats());
        assertEquals(100, response.getTotalSeats());

        verify(flightRepository).flush();
    }

    // ==========================
    // Delete Flight
    // ==========================

    @Test
    void shouldRejectDeletingFlightWithReservedSeats() {

        Flight flight = createExistingFlight();

        Long id = flight.getId();

        when(flightRepository.findByIdForUpdate(id))
                .thenReturn(Optional.of(flight));

        assertThatThrownBy(
                () -> flightService.deleteFlight(id)
        ).isInstanceOfSatisfying(
                ResponseStatusException.class,
                exception -> assertThat(exception.getStatusCode())
                        .isEqualTo(HttpStatus.CONFLICT)
        );

        verify(flightRepository, never())
                .delete(any(Flight.class));

        verify(flightRepository, never()).flush();
    }

    @Test
    void shouldDeleteFlightWhenNoSeatsAreReserved() {

        Flight flight = createExistingFlight();

        flight.setAvailableSeats(flight.getTotalSeats());

        when(flightRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(flight));

        flightService.deleteFlight(1L);

        verify(flightRepository)
                .findByIdForUpdate(1L);

        verify(flightRepository).delete(flight);

        verify(flightRepository).flush();
    }

    @Test
    void shouldRejectDeletingMissingFlight() {

        when(flightRepository.findByIdForUpdate(99L))
                .thenReturn(Optional.empty());

        assertThrows(
                FlightNotFoundException.class,
                () -> flightService.deleteFlight(99L)
        );

        verify(flightRepository)
                .findByIdForUpdate(99L);

        verify(flightRepository, never())
                .delete(any(Flight.class));

        verify(flightRepository, never()).flush();
    }
}