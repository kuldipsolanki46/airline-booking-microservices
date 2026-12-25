CREATE TABLE booking_outbox (

                                sequence_id BIGSERIAL PRIMARY KEY,

                                event_id UUID NOT NULL UNIQUE,

                                booking_id UUID NOT NULL
                                    REFERENCES bookings(id),

                                event_type VARCHAR(50) NOT NULL,

                                payload JSONB NOT NULL,

                                created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

                                published_at TIMESTAMPTZ,

                                CONSTRAINT uk_booking_outbox_event
                                    UNIQUE (booking_id, event_type),

                                CONSTRAINT chk_booking_outbox_type
                                    CHECK (
                                        event_type IN (
                                                       'BOOKING_CONFIRMED',
                                                       'BOOKING_CANCELLED'
                                            )
                                        )
);

CREATE INDEX idx_booking_outbox_unpublished
    ON booking_outbox (sequence_id)
    WHERE published_at IS NULL;

CREATE INDEX idx_booking_outbox_booking_unpublished
    ON booking_outbox (booking_id, sequence_id)
    WHERE published_at IS NULL;