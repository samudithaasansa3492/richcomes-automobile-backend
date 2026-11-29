-- =====================================================
-- MEMBER 06 - NOTIFICATION DELIVERY TRACKING
-- Purpose: Track actual provider delivery status
-- without modifying existing notification status.
-- =====================================================

ALTER TABLE garage.notifications

    ADD COLUMN delivery_status VARCHAR(30)
        NOT NULL DEFAULT 'UNKNOWN',

    ADD COLUMN delivered_at TIMESTAMPTZ,

    ADD COLUMN provider_error_code VARCHAR(100),

    ADD COLUMN last_callback_at TIMESTAMPTZ;


-- =====================================================
-- DELIVERY STATUS VALIDATION
-- =====================================================

ALTER TABLE garage.notifications

    ADD CONSTRAINT chk_notification_delivery_status

    CHECK (
        delivery_status IN (
            'UNKNOWN',
            'QUEUED',
            'SENDING',
            'SENT',
            'DELIVERED',
            'UNDELIVERED',
            'FAILED'
        )
    );


-- =====================================================
-- DELIVERY STATUS INDEX
-- =====================================================

CREATE INDEX idx_notifications_delivery_status
    ON garage.notifications (delivery_status);


-- =====================================================
-- COLUMN DOCUMENTATION
-- =====================================================

COMMENT ON COLUMN garage.notifications.delivery_status
    IS 'Actual delivery status reported by the notification provider';

COMMENT ON COLUMN garage.notifications.delivered_at
    IS 'Timestamp when delivery was confirmed';

COMMENT ON COLUMN garage.notifications.provider_error_code
    IS 'Error code returned by the notification provider';

COMMENT ON COLUMN garage.notifications.last_callback_at
    IS 'Timestamp of the last processed provider callback';


-- =====================================================
-- END OF MIGRATION
-- =====================================================
