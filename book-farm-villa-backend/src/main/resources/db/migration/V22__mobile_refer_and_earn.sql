-- Mobile app Refer & Earn (Slice 4): referral codes, creator coupons and
-- listing-partner 1%. New tables only, plus two nullable columns on
-- properties. The existing website lead-referral table `referrals`
-- (Referral entity, NEW -> CONTACTED -> CONVERTED) is a different feature
-- and is not touched or repurposed here.
--
-- Rules: a referred friend's FIRST confirmed booking earns the referrer
-- their earning_percent (default 2%) of the venue amount (excluding GST
-- and coupon/discount), never on their own booking. Default limit is 5
-- referred people; creators are unlimited with an admin-set percent.
-- Creator coupons are admin-created (default Rs 1000 discount, applied
-- after GST so it never reduces the earning base), one use per customer,
-- own coupon blocked; the creator earns earning_percent (default 2%) of
-- the venue amount. A property's listing referrer (attached by admin
-- only) earns 1% of the venue amount on EVERY booking of that property.
-- Earnings stay pending until checkout/completion (available_at is
-- modelled like Slice 3: check-out date at end_time, default 11:00 AM
-- IST, + 12 hours; a booking marked COMPLETED releases earlier).
-- One earning row per (booking, source) so recording is idempotent.
CREATE TABLE referral_profiles (
    id VARCHAR(36) PRIMARY KEY,
    user_id VARCHAR(36) NOT NULL UNIQUE REFERENCES users(id),
    code VARCHAR(20) NOT NULL UNIQUE,
    referral_limit INTEGER NOT NULL DEFAULT 5,
    unlimited BOOLEAN NOT NULL DEFAULT FALSE,
    creator BOOLEAN NOT NULL DEFAULT FALSE,
    earning_percent NUMERIC(5,2) NOT NULL DEFAULT 2,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    modified_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT chk_referral_profiles_limit CHECK (referral_limit >= 0),
    CONSTRAINT chk_referral_profiles_percent CHECK (
        earning_percent >= 0 AND earning_percent <= 100)
);

CREATE TABLE referral_joins (
    id VARCHAR(36) PRIMARY KEY,
    referrer_user_id VARCHAR(36) NOT NULL REFERENCES users(id),
    referred_user_id VARCHAR(36) NOT NULL UNIQUE REFERENCES users(id),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    modified_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT chk_referral_joins_not_self CHECK (referrer_user_id <> referred_user_id)
);

CREATE INDEX idx_referral_joins_referrer_user_id ON referral_joins(referrer_user_id);

-- Admin-created creator coupons. creator_user_id is nullable because a
-- creator may be onboarded by name/mobile before they sign up in the app;
-- the earning then resolves the user by creator_phone at booking time.
-- user_limit is the maximum number of customers who may redeem (one use
-- per customer); NULL means no cap.
CREATE TABLE creator_coupons (
    id VARCHAR(36) PRIMARY KEY,
    code VARCHAR(30) NOT NULL UNIQUE,
    creator_user_id VARCHAR(36) REFERENCES users(id),
    creator_name VARCHAR(100) NOT NULL,
    creator_phone VARCHAR(20) NOT NULL,
    discount_amount NUMERIC(12,2) NOT NULL DEFAULT 1000,
    user_limit INTEGER,
    earning_percent NUMERIC(5,2) NOT NULL DEFAULT 2,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    modified_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT chk_creator_coupons_discount CHECK (discount_amount > 0),
    CONSTRAINT chk_creator_coupons_user_limit CHECK (user_limit IS NULL OR user_limit > 0),
    CONSTRAINT chk_creator_coupons_percent CHECK (
        earning_percent >= 0 AND earning_percent <= 100)
);

CREATE TABLE coupon_redemptions (
    id VARCHAR(36) PRIMARY KEY,
    coupon_id VARCHAR(36) NOT NULL REFERENCES creator_coupons(id),
    user_id VARCHAR(36) NOT NULL REFERENCES users(id),
    booking_id VARCHAR(36) UNIQUE REFERENCES bookings(id),
    discount_amount NUMERIC(12,2) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    modified_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_coupon_redemptions_coupon_user UNIQUE (coupon_id, user_id),
    CONSTRAINT chk_coupon_redemptions_discount CHECK (discount_amount > 0)
);

CREATE INDEX idx_coupon_redemptions_coupon_id ON coupon_redemptions(coupon_id);

CREATE TABLE referral_earnings (
    id VARCHAR(36) PRIMARY KEY,
    booking_id VARCHAR(36) NOT NULL REFERENCES bookings(id),
    earner_user_id VARCHAR(36) NOT NULL REFERENCES users(id),
    source_type VARCHAR(20) NOT NULL,
    source_user_id VARCHAR(36) REFERENCES users(id),
    coupon_id VARCHAR(36) REFERENCES creator_coupons(id),
    property_id VARCHAR(36) REFERENCES properties(id),
    venue_amount NUMERIC(12,2) NOT NULL,
    percent NUMERIC(5,2) NOT NULL,
    amount NUMERIC(12,2) NOT NULL,
    available_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    modified_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_referral_earnings_booking_source UNIQUE (booking_id, source_type),
    CONSTRAINT chk_referral_earnings_amounts CHECK (
        venue_amount >= 0 AND percent >= 0 AND percent <= 100 AND amount >= 0)
);

CREATE INDEX idx_referral_earnings_earner_user_id ON referral_earnings(earner_user_id);
CREATE INDEX idx_referral_earnings_booking_id ON referral_earnings(booking_id);

-- Listing referral: who listed this property, attached by admin only.
-- Nullable/additive; phone is kept for a listing partner who has not
-- signed up yet (earning resolves the user by phone at booking time, so
-- the team should link the user once they register with that number).
ALTER TABLE properties
    ADD COLUMN listing_referrer_user_id VARCHAR(36) REFERENCES users(id) ON DELETE SET NULL;
ALTER TABLE properties
    ADD COLUMN listing_referrer_phone VARCHAR(20);

CREATE INDEX idx_properties_listing_referrer_user_id ON properties(listing_referrer_user_id);
