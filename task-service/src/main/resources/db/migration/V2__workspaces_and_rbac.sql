CREATE TABLE workspace_members_projection (
    workspace_id     UUID        NOT NULL,
    user_id          UUID        NOT NULL,
    workspace_role   VARCHAR(32) NOT NULL,
    workspace_status VARCHAR(32) NOT NULL,
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (workspace_id, user_id)
);

ALTER TABLE projects
    ADD COLUMN workspace_id UUID NULL,
    ADD COLUMN visibility   VARCHAR(32) NOT NULL DEFAULT 'PRIVATE',
    ADD COLUMN created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    ADD CONSTRAINT chk_projects_visibility CHECK (visibility IN ('WORKSPACE', 'PRIVATE'));

CREATE INDEX idx_projects_workspace_id ON projects (workspace_id);

CREATE TABLE project_members (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id UUID        NOT NULL REFERENCES projects (id) ON DELETE CASCADE,
    user_id    UUID        NOT NULL,
    role       VARCHAR(32) NOT NULL,
    CONSTRAINT uq_project_members_project_user UNIQUE (project_id, user_id),
    CONSTRAINT chk_project_members_role
        CHECK (role IN ('PROJECT_OWNER', 'PROJECT_CONTRIBUTOR', 'PROJECT_VIEWER'))
);

ALTER TABLE tasks
    ADD COLUMN workspace_id UUID NULL,
    ADD COLUMN priority     VARCHAR(32) NOT NULL DEFAULT 'MEDIUM',
    ADD COLUMN position     BIGINT NULL,
    ADD COLUMN created_by   UUID NULL,
    ADD COLUMN created_at   TIMESTAMPTZ NULL,
    ADD CONSTRAINT chk_tasks_priority CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'URGENT'));

UPDATE tasks t
SET workspace_id = p.workspace_id,
    created_by   = p.owner_id,
    created_at   = t.updated_at
FROM projects p
WHERE p.id = t.project_id;

UPDATE tasks t
SET position = sub.rn * 1000
FROM (
    SELECT id, row_number() OVER (PARTITION BY project_id, status ORDER BY updated_at, id) AS rn
    FROM tasks
) sub
WHERE sub.id = t.id;

ALTER TABLE tasks
    ALTER COLUMN position SET NOT NULL,
    ALTER COLUMN created_by SET NOT NULL,
    ALTER COLUMN created_at SET NOT NULL;

CREATE INDEX idx_tasks_project_status_position ON tasks (project_id, status, position);
CREATE INDEX idx_tasks_workspace_project ON tasks (workspace_id, project_id);
