-- BFV Listing Partner sign-up photos (compulsory in the app).
-- Aadhaar image is private: stored in the database only, never a public
-- URL, and served solely by the ADMIN-only aadhaar-image endpoint.
-- Profile photo is shown to admin (waiting list) and returned to the
-- listing partner on login so the team can match the face with Aadhaar.
ALTER TABLE users
    ADD COLUMN listing_aadhaar_image BYTEA,
    ADD COLUMN listing_aadhaar_content_type VARCHAR(50),
    ADD COLUMN listing_profile_photo BYTEA,
    ADD COLUMN listing_profile_photo_content_type VARCHAR(50);
