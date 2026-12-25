ALTER TABLE bookings
DROP CONSTRAINT chk_booking_status;

ALTER TABLE bookings
    ADD CONSTRAINT chk_booking_status
        CHECK (
            status IN (
                       'PENDING',
                       'CONFIRMED',
                       'REJECTED',
                       'CANCEL_PENDING',
                       'CANCELLED'
                )
            );

CREATE INDEX idx_bookings_status_updated_at
    ON bookings (status, updated_at);