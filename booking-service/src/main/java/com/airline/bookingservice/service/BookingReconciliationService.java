package com.airline.bookingservice.service;

import com.airline.bookingservice.entity.Booking;
import com.airline.bookingservice.entity.BookingStatus;
import com.airline.bookingservice.repository.BookingRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class BookingReconciliationService {

    private final BookingRepository bookingRepository;

    private final BookingWorkflowService bookingWorkflowService;

    private final BookingCancellationService cancellationService;

    @Scheduled(
            fixedDelayString =
                    "${app.booking.reconciliation-delay-ms:15000}",

            initialDelayString =
                    "${app.booking.reconciliation-initial-delay-ms:10000}"
    )
    public void reconcilePendingBookings() {

        List<Booking> pendingBookings =
                bookingRepository
                        .findTop20ByStatusInOrderByUpdatedAtAsc(
                                List.of(
                                        BookingStatus.PENDING,
                                        BookingStatus.CANCEL_PENDING
                                )
                        );

        if (pendingBookings.isEmpty()) {
            return;
        }

        log.info(
                "Reconciling {} pending bookings",
                pendingBookings.size()
        );

        for (Booking booking : pendingBookings) {

            try {

                if (booking.getStatus()
                        == BookingStatus.PENDING) {

                    bookingWorkflowService.processBooking(
                            booking.getId(),
                            booking.getUserId()
                    );

                } else if (booking.getStatus()
                        == BookingStatus.CANCEL_PENDING) {

                    cancellationService.processCancellation(
                            booking.getId(),
                            booking.getUserId()
                    );
                }

            } catch (Exception exception) {

                log.warn(
                        "Reconciliation failed for booking {}: {}",
                        booking.getId(),
                        exception.getClass().getSimpleName()
                );
            }
        }
    }
}