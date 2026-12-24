-- BFV Listing Partner app: admin-managed listing partner accounts
-- (role LISTING_PARTNER in the existing users table; role is VARCHAR(20),
-- no schema change needed for the new value), property submission with
-- the submitter auto-attached as listing referrer (existing
-- listing_referrer_user_id / listing_referrer_phone from V22), and
-- support tickets in LISTING mode.
--
-- Everything here is additive/nullable: existing website users,
-- properties and tickets are untouched. A closed account
-- (account_closed = TRUE) cannot log in by password or OTP until admin
-- activates it; its data is retained.

ALTER TABLE users
    ADD COLUMN account_closed BOOLEAN NOT NULL DEFAULT FALSE;

-- Owner lookup by mobile and listing-partner account list by role.
CREATE INDEX IF NOT EXISTS idx_users_phone ON users(phone);
CREATE INDEX IF NOT EXISTS idx_users_role ON users(role);

-- Listing-partner submission details on properties (all nullable).
ALTER TABLE properties ADD COLUMN area VARCHAR(255);
ALTER TABLE properties ADD COLUMN weekend_price NUMERIC(12,2);
ALTER TABLE properties ADD COLUMN min_guests INTEGER;
ALTER TABLE properties ADD COLUMN extra_guest_price NUMERIC(12,2);
ALTER TABLE properties ADD COLUMN bedrooms INTEGER;
ALTER TABLE properties ADD COLUMN contact_name VARCHAR(255);
ALTER TABLE properties ADD COLUMN owner_name VARCHAR(255);
ALTER TABLE properties ADD COLUMN price_per_plate BOOLEAN;

-- Support tickets: allow the LISTING mode alongside CUSTOMER/PARTNER.
ALTER TABLE support_tickets DROP CONSTRAINT chk_support_tickets_mode;
ALTER TABLE support_tickets
    ADD CONSTRAINT chk_support_tickets_mode
    CHECK (mode IN ('CUSTOMER', 'PARTNER', 'LISTING'));
