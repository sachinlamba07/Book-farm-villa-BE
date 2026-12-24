-- Mobile app Partner Mode: link a property to its owner login (users table).
-- There was no ownership link before: properties had no vendor/partner/user
-- column, partners is only a public enquiry table, and vendors are not
-- linked to properties. Additive and nullable: existing properties keep
-- owner_user_id NULL and are unchanged on the website; the team assigns the
-- owner (admin assignment flow is a later slice) before a partner sees the
-- property in the app. ON DELETE SET NULL so deleting a user never deletes
-- a listing or its booking history.
ALTER TABLE properties
    ADD COLUMN owner_user_id VARCHAR(36) REFERENCES users(id) ON DELETE SET NULL;

CREATE INDEX idx_properties_owner_user_id ON properties(owner_user_id);
