-- V38: Record payout source (LISTING / PROMO) on payout_requests so Listing
-- Partner 1% and Promo Partner 2% balances stay strictly isolated and Admin
-- Payouts clearly labels every request. Legacy rows remain NULL (never guessed).

ALTER TABLE payout_requests
    ADD COLUMN source VARCHAR(20) NULL;

ALTER TABLE payout_requests
    ADD CONSTRAINT chk_payout_requests_source
        CHECK (source IS NULL OR source IN ('LISTING', 'PROMO'));

CREATE INDEX idx_payout_requests_source_status
    ON payout_requests (source, status, created_at DESC);

CREATE INDEX idx_payout_requests_user_source
    ON payout_requests (user_id, source, created_at DESC);
