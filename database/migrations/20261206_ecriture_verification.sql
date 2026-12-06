-- Apply before deploying the verification API. Safe to run again.
BEGIN;
ALTER TABLE ecriture
    ADD COLUMN IF NOT EXISTS status VARCHAR(20) NOT NULL DEFAULT 'UNVERIFIED'
        CHECK (status IN ('UNVERIFIED', 'VERIFIED'));
UPDATE ecriture SET status = 'UNVERIFIED' WHERE status IS NULL;
ALTER TABLE ecriture ALTER COLUMN status SET DEFAULT 'UNVERIFIED';
ALTER TABLE ecriture ALTER COLUMN status SET NOT NULL;
CREATE INDEX IF NOT EXISTS idx_ecriture_unverified_piece_id
    ON ecriture (piece_id, id) WHERE status = 'UNVERIFIED';
COMMIT;
