-- Why the team rejected a partner/listing-partner property.
-- Shown only to the submitter in their app; never to customers.
ALTER TABLE properties ADD COLUMN IF NOT EXISTS rejection_reason VARCHAR(500);
