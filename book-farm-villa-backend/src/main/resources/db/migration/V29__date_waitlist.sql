-- Cancel-date waitlist (Phase 1): a customer waiting for one booked date
-- on one property to open up. One entry per user + property + date, so
-- joining twice is idempotent. Additive only - no existing table or
-- booking/cancel flow is touched.
CREATE TABLE date_waitlist_entries (
    id VARCHAR(36) PRIMARY KEY,
    user_id VARCHAR(36) NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    property_id VARCHAR(36) NOT NULL REFERENCES properties(id) ON DELETE CASCADE,
    waitlist_date DATE NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'WAITING',
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    modified_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_date_waitlist_user_property_date
        UNIQUE (user_id, property_id, waitlist_date)
);
CREATE INDEX idx_date_waitlist_property_date
    ON date_waitlist_entries(property_id, waitlist_date);
CREATE INDEX idx_date_waitlist_user_id ON date_waitlist_entries(user_id);
