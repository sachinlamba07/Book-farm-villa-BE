-- Listing Partner submission: the owner mobile typed in the form was
-- kept only through the owner_user_id link, so if that link was ever
-- missing (or pointed at a duplicate placeholder account for the same
-- number) the owner number disappeared and the property did not show
-- when the owner logged in with that number. Store the number on the
-- property itself (additive/nullable; existing rows untouched except
-- a backfill from the already-linked owner account).
ALTER TABLE properties ADD COLUMN owner_mobile VARCHAR(20);

UPDATE properties p
SET owner_mobile = right(regexp_replace(u.phone, '\D', '', 'g'), 10)
FROM users u
WHERE p.owner_user_id = u.id
  AND p.owner_mobile IS NULL
  AND u.phone IS NOT NULL
  AND length(regexp_replace(u.phone, '\D', '', 'g')) >= 10;

CREATE INDEX IF NOT EXISTS idx_properties_owner_mobile ON properties(owner_mobile);
