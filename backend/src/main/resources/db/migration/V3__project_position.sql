-- The order of the cards on the dashboard, chosen by dragging them (0 = first).
-- Existing projects keep the order they had (by creation date), per owner.
ALTER TABLE project ADD COLUMN position INT NOT NULL DEFAULT 0;

UPDATE project p
SET position = ordered.n
FROM (SELECT id, row_number() OVER (PARTITION BY owner_id ORDER BY created_at) - 1 AS n FROM project) ordered
WHERE p.id = ordered.id;

DROP INDEX project_owner_ix;
CREATE INDEX project_owner_ix ON project (owner_id, position);
