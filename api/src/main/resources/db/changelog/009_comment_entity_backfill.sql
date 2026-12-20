-- Comments written through /vulnerabilities/{id}/comments since 002 carry only vulnerability_id.
-- Give them the entity reference every comment is now read by.
UPDATE comments
SET entity_type = 'VULNERABILITY', entity_id = vulnerability_id
WHERE vulnerability_id IS NOT NULL AND (entity_type IS NULL OR entity_id IS NULL);
