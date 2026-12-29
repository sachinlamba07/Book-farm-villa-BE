-- Aadhaar card BACK photo from BFV Listing Partner sign-up.
-- PRIVATE: database bytes only, served only by the ADMIN-only
-- /api/admin/listing-partners/{id}/aadhaar-back-image endpoint.
ALTER TABLE users ADD COLUMN IF NOT EXISTS listing_aadhaar_back_image BYTEA;
ALTER TABLE users ADD COLUMN IF NOT EXISTS listing_aadhaar_back_content_type VARCHAR(50);
