-- BFV Listing Partner additions:
-- 1) must_change_password & temporary password expiry/audit fields on users
-- 2) listing_partner_password_reset_requests (document-verified forgot password)
-- 3) in_app_notifications (per-user in-app bell notifications)
-- 4) unlock_notified dedup flags on partner_earnings and referral_earnings

ALTER TABLE users
    ADD COLUMN must_change_password BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN temp_password_expires_at TIMESTAMPTZ NULL,
    ADD COLUMN temp_password_issued_at TIMESTAMPTZ NULL,
    ADD COLUMN temp_password_issued_by_user_id VARCHAR(36) NULL REFERENCES users(id) ON DELETE SET NULL;

CREATE TABLE listing_partner_password_reset_requests (
    id                      VARCHAR(36) PRIMARY KEY,
    user_id                 VARCHAR(36) NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    email                   VARCHAR(255) NOT NULL,
    mobile                  VARCHAR(30) NOT NULL,
    status                  VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    requested_at            TIMESTAMPTZ NOT NULL,
    processed_at            TIMESTAMPTZ NULL,
    processed_by_user_id    VARCHAR(36) NULL REFERENCES users(id) ON DELETE SET NULL,
    temp_password_expires_at TIMESTAMPTZ NULL,
    created_at              TIMESTAMPTZ NOT NULL,
    modified_at             TIMESTAMPTZ NOT NULL,
    CONSTRAINT chk_lp_pwd_reset_status CHECK (status IN ('PENDING', 'ISSUED', 'REJECTED'))
);

CREATE UNIQUE INDEX uq_lp_pwd_reset_pending_user
    ON listing_partner_password_reset_requests(user_id)
    WHERE status = 'PENDING';

CREATE INDEX idx_lp_pwd_reset_status_requested
    ON listing_partner_password_reset_requests(status, requested_at DESC);

CREATE TABLE in_app_notifications (
    id          VARCHAR(36) PRIMARY KEY,
    user_id     VARCHAR(36) NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    type        VARCHAR(50) NOT NULL,
    title       VARCHAR(255) NOT NULL,
    body        TEXT NOT NULL,
    target_type VARCHAR(40) NULL,
    target_id   VARCHAR(100) NULL,
    is_read     BOOLEAN NOT NULL DEFAULT FALSE,
    read_at     TIMESTAMPTZ NULL,
    created_at  TIMESTAMPTZ NOT NULL,
    modified_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_in_app_notifications_user_created
    ON in_app_notifications(user_id, created_at DESC);

CREATE INDEX idx_in_app_notifications_user_unread
    ON in_app_notifications(user_id)
    WHERE is_read = FALSE;

ALTER TABLE partner_earnings
    ADD COLUMN unlock_notified BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE partner_earnings
SET unlock_notified = TRUE
WHERE locked_opens_at <= NOW();

ALTER TABLE referral_earnings
    ADD COLUMN unlock_notified BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE referral_earnings
SET unlock_notified = TRUE
WHERE available_at <= NOW();
