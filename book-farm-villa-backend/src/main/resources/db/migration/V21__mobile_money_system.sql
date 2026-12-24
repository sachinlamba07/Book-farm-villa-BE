-- Mobile app money system (Slice 3): partner earnings, payout details and
-- payout requests. New tables only; no existing table/column is changed.
-- Money base is the venue amount (excluding GST and coupon/discount).
-- Advance split of the venue amount: 20% partner withdrawal share (opens
-- 7 days before the booking/check-in date at 2:00 PM IST), 10% company
-- commission, 10% locked until checkout/completion + 12 hours.
-- One earning row per booking (booking_id UNIQUE) so creation is idempotent.
-- FKs use the default NO ACTION on delete: money history must never vanish
-- silently when a booking/user row is removed.
CREATE TABLE partner_earnings (
    id VARCHAR(36) PRIMARY KEY,
    booking_id VARCHAR(36) NOT NULL UNIQUE REFERENCES bookings(id),
    partner_user_id VARCHAR(36) NOT NULL REFERENCES users(id),
    venue_amount NUMERIC(12,2) NOT NULL,
    withdrawal_share_amount NUMERIC(12,2) NOT NULL,
    commission_amount NUMERIC(12,2) NOT NULL,
    locked_amount NUMERIC(12,2) NOT NULL,
    withdrawal_opens_at TIMESTAMP WITH TIME ZONE NOT NULL,
    locked_opens_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    modified_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT chk_partner_earnings_amounts CHECK (
        venue_amount >= 0 AND withdrawal_share_amount >= 0
        AND commission_amount >= 0 AND locked_amount >= 0)
);

CREATE INDEX idx_partner_earnings_partner_user_id ON partner_earnings(partner_user_id);

-- Where a partner's payout goes. One row per user; the full account number /
-- UPI id is only ever returned by the admin payout API, partner-facing DTOs
-- mask it.
CREATE TABLE payout_details (
    id VARCHAR(36) PRIMARY KEY,
    user_id VARCHAR(36) NOT NULL UNIQUE REFERENCES users(id),
    method VARCHAR(20) NOT NULL,
    account_holder_name VARCHAR(255),
    account_number VARCHAR(34),
    ifsc VARCHAR(11),
    upi_id VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    modified_at TIMESTAMP WITH TIME ZONE NOT NULL
);

-- A partner's request to withdraw from their available balance. Account
-- details are snapshotted onto the request at creation time, so later edits
-- to payout_details never change where an already-requested payout goes.
-- A FAILED payout must carry a remark; its amount returns to the available
-- balance (only REQUESTED and PAID payouts deduct from it).
CREATE TABLE payout_requests (
    id VARCHAR(36) PRIMARY KEY,
    user_id VARCHAR(36) NOT NULL REFERENCES users(id),
    amount NUMERIC(12,2) NOT NULL,
    method VARCHAR(20) NOT NULL,
    account_holder_name VARCHAR(255),
    account_number VARCHAR(34),
    ifsc VARCHAR(11),
    upi_id VARCHAR(255),
    status VARCHAR(20) NOT NULL,
    remark VARCHAR(1000),
    processed_by_user_id VARCHAR(36) REFERENCES users(id),
    processed_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    modified_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT chk_payout_requests_amount CHECK (amount > 0),
    CONSTRAINT chk_payout_requests_failed_remark CHECK (
        status <> 'FAILED' OR (remark IS NOT NULL AND length(trim(remark)) > 0))
);

CREATE INDEX idx_payout_requests_user_id ON payout_requests(user_id);
CREATE INDEX idx_payout_requests_status ON payout_requests(status);
