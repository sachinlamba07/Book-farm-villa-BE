-- V37: Promo Partner / Content Creator coupon system + Part A duplicate-unlock guard
-- Additive only; existing migrations V1-V36 are untouched.

-- 1) Dual-role flag on users so a LISTING_PARTNER can also hold PROMO_PARTNER
--    access without breaking existing @PreAuthorize("hasRole('LISTING_PARTNER')") checks.
ALTER TABLE users
    ADD COLUMN promo_partner_enabled BOOLEAN NOT NULL DEFAULT FALSE;

-- 2) Content Creator metadata & rules on existing creator_coupons table
ALTER TABLE creator_coupons
    ADD COLUMN creator_email VARCHAR(255) NULL,
    ADD COLUMN instagram_id VARCHAR(150) NULL,
    ADD COLUMN facebook_id VARCHAR(150) NULL,
    ADD COLUMN min_venue_amount NUMERIC(12, 2) NULL,
    ADD COLUMN created_by_admin_id VARCHAR(36) NULL REFERENCES users(id) ON DELETE SET NULL,
    ADD COLUMN updated_by_admin_id VARCHAR(36) NULL REFERENCES users(id) ON DELETE SET NULL;

ALTER TABLE creator_coupons
    ADD CONSTRAINT chk_creator_coupons_min_venue
        CHECK (min_venue_amount IS NULL OR min_venue_amount >= 0);

CREATE UNIQUE INDEX uq_creator_coupons_email_lower
    ON creator_coupons (LOWER(creator_email))
    WHERE creator_email IS NOT NULL;

CREATE INDEX idx_creator_coupons_phone
    ON creator_coupons (creator_phone);

-- 3) Customer phone/email snapshot on coupon_redemptions for strict one-use checks
ALTER TABLE coupon_redemptions
    ADD COLUMN customer_phone VARCHAR(20) NULL,
    ADD COLUMN customer_email VARCHAR(255) NULL;

CREATE INDEX idx_coupon_redemptions_coupon_phone
    ON coupon_redemptions (coupon_id, customer_phone)
    WHERE customer_phone IS NOT NULL;

CREATE INDEX idx_coupon_redemptions_coupon_email
    ON coupon_redemptions (coupon_id, LOWER(customer_email))
    WHERE customer_email IS NOT NULL;

-- 4) Optional coupon code snapshot on bookings (authoritative link remains coupon_redemptions)
ALTER TABLE bookings
    ADD COLUMN coupon_code VARCHAR(30) NULL;

-- 5) Prevent duplicate EARNING_UNLOCKED in-app notifications even under concurrent jobs
DELETE FROM in_app_notifications a
USING in_app_notifications b
WHERE a.id > b.id
  AND a.type = 'EARNING_UNLOCKED'
  AND b.type = 'EARNING_UNLOCKED'
  AND a.user_id = b.user_id
  AND a.target_type = b.target_type
  AND a.target_id = b.target_id
  AND a.target_type IS NOT NULL
  AND a.target_id IS NOT NULL;

CREATE UNIQUE INDEX uq_in_app_notif_earning_unlock
    ON in_app_notifications (user_id, type, target_type, target_id)
    WHERE type = 'EARNING_UNLOCKED' AND target_type IS NOT NULL AND target_id IS NOT NULL;
