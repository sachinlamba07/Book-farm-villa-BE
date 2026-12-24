-- Mobile app: link a booking to the logged-in customer (users table).
-- Additive and nullable: existing admin/website bookings keep working with
-- customer_user_id NULL; only bookings created from the mobile app (or
-- backfilled by the team later) carry the link. ON DELETE SET NULL so
-- deleting a user never deletes booking history.
ALTER TABLE bookings
    ADD COLUMN customer_user_id VARCHAR(36) REFERENCES users(id) ON DELETE SET NULL;

CREATE INDEX idx_bookings_customer_user_id ON bookings(customer_user_id);
