CREATE TABLE notifications (

                               event_id UUID PRIMARY KEY,

                               user_id BIGINT NOT NULL,

                               booking_id UUID NOT NULL,

                               flight_id BIGINT NOT NULL,

                               event_type VARCHAR(50) NOT NULL,

                               message TEXT NOT NULL,

                               occurred_at TIMESTAMPTZ NOT NULL,

                               created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

                               read_at TIMESTAMPTZ,

                               CONSTRAINT chk_notification_event_type
                                   CHECK (
                                       event_type IN (
                                                      'BOOKING_CONFIRMED',
                                                      'BOOKING_CANCELLED'
                                           )
                                       )
);

CREATE INDEX idx_notifications_user_created_at
    ON notifications (user_id, created_at DESC);