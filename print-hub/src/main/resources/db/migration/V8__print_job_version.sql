-- Optimistic locking: a status update from the Fiery check and counts entered by staff at the same moment
-- can no longer overwrite each other (the second one is retried / asked again).
ALTER TABLE print_job ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
