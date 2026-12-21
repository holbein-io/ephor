DROP TABLE sbom_packages;

-- One SBOM per image: keep the latest.
DELETE FROM sbom_documents d
USING sbom_documents n
WHERE n.image_reference = d.image_reference
  AND (n.last_seen, n.id) > (d.last_seen, d.id);

ALTER TABLE sbom_documents DROP CONSTRAINT sbom_documents_image_reference_content_hash_key;
DROP INDEX idx_sbom_documents_image_ref;
DROP INDEX idx_sbom_documents_latest;
ALTER TABLE sbom_documents ADD CONSTRAINT sbom_documents_image_reference_key UNIQUE (image_reference);
CREATE INDEX idx_sbom_documents_last_seen ON sbom_documents(last_seen);
