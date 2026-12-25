CREATE TABLE bookings (

                          id UUID PRIMARY KEY,

                          user_id BIGINT NOT NULL,

                          flight_id BIGINT NOT NULL,

                          idempotency_key UUID NOT NULL,

                          seat_count INTEGER NOT NULL,

                          unit_price NUMERIC(19, 2),

                          total_price NUMERIC(19, 2),

                          status VARCHAR(20) NOT NULL,

                          failure_reason VARCHAR(255),

                          created_at TIMESTAMPTZ NOT NULL,

                          updated_at TIMESTAMPTZ NOT NULL,

                          CONSTRAINT uk_booking_user_idempotency
                              UNIQUE (user_id, idempotency_key),

                          CONSTRAINT chk_booking_seat_count
                              CHECK (seat_count > 0),

                          CONSTRAINT chk_booking_status
                              CHECK (
                                  status IN (
                                             'PENDING',
                                             'CONFIRMED',
                                             'REJECTED'
                                      )
                                  ),

                          CONSTRAINT chk_confirmed_booking_price
                              CHECK (
                                  status <> 'CONFIRMED'
                                      OR (
                                      unit_price IS NOT NULL
                                          AND total_price IS NOT NULL
                                          AND unit_price >= 0
                                          AND total_price = unit_price * seat_count
                                      )
                                  )
);

CREATE INDEX idx_bookings_user_id
    ON bookings(user_id);

CREATE INDEX idx_bookings_status
    ON bookings(status);