ALTER TABLE driver_verifications
    ALTER COLUMN document_url DROP NOT NULL;

ALTER TABLE driver_verifications
    ADD COLUMN submission_batch_id UUID,
    ADD COLUMN document_data BYTEA,
    ADD COLUMN document_file_name VARCHAR(255),
    ADD COLUMN document_content_type VARCHAR(100),
    ADD COLUMN document_size BIGINT;

-- Les anciennes soumissions étaient des URLs. Elles restent historiques mais ne sont plus
-- créées par l'application. Les nouvelles soumissions utilisent obligatoirement le binaire.

-- La colonne URL historique devient optionnelle : les nouvelles pièces sont stockées en BYTEA.


UPDATE driver_verifications
SET submission_batch_id = id
WHERE submission_batch_id IS NULL;

ALTER TABLE driver_verifications
    ALTER COLUMN submission_batch_id SET NOT NULL;

CREATE INDEX idx_driver_verifications_batch ON driver_verifications (submission_batch_id);
