-- Partner Accept Booking + Check-in/Check-out (mobile Partner Mode).
-- Additive nullable columns only; existing bookings keep NULL = not done yet.
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS partner_accepted_at TIMESTAMPTZ;
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS partner_checkin_at TIMESTAMPTZ;
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS partner_checkout_at TIMESTAMPTZ;
