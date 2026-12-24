ALTER TABLE seat_reservations
    DROP CONSTRAINT chk_reservation_seat_count;

ALTER TABLE seat_reservations
    ADD CONSTRAINT chk_reservation_seat_count
    CHECK (
        seat_count > 0
        OR
        (seat_count = 0 AND status = 'RELEASED')
    );