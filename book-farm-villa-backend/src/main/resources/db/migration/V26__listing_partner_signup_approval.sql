-- BFV Listing Partner self sign-up with admin approval.
-- WAITING = signed up in the app, login blocked until admin approves.
-- APPROVED = default for every existing user and admin-created account,
-- so website/customer/partner logins are untouched. REJECTED = admin
-- rejected the sign-up (account_closed also set TRUE).
ALTER TABLE users
    ADD COLUMN listing_approval_status VARCHAR(20) NOT NULL DEFAULT 'APPROVED';
