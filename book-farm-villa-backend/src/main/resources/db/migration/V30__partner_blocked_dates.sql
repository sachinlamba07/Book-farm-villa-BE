-- Partner calendar: dates the property owner has blocked (venue closed /
-- already given offline). One row per property + date, so blocking twice
-- is idempotent. Additive only - no existing table is touched. Blocked
-- dates are merged into the public booked-dates response, so the app and
-- the website calendar both show them as unavailable, and booking
-- creation rejects them.
CREATE TABLE property_blocked_dates (
    id VARCHAR(36) PRIMARY KEY,
    property_id VARCHAR(36) NOT NULL REFERENCES properties(id) ON DELETE CASCADE,
    blocked_date DATE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    modified_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_property_blocked_date
        UNIQUE (property_id, blocked_date)
);
CREATE INDEX idx_property_blocked_dates_property_date
    ON property_blocked_dates(property_id, blocked_date);
