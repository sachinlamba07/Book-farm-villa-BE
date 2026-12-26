-- Police Verification document photo from listing partner sign-up.
-- Sensitive like Aadhaar: private database bytes only, never a public
-- URL, served solely by the ADMIN-only police-verification-image endpoint.
ALTER TABLE users
    ADD COLUMN listing_police_verification_image BYTEA,
    ADD COLUMN listing_police_verification_content_type VARCHAR(50);
