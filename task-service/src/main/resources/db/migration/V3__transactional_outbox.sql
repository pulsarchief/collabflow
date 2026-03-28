ALTER TABLE projects
    ADD COLUMN event_sequence BIGINT NOT NULL DEFAULT 0;

CREATE TABLE outbox_events (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workspace_id    UUID        NOT NULL,
    project_id      UUID        NOT NULL REFERENCES projects (id) ON DELETE CASCADE,
    sequence_number BIGINT      NOT NULL,
    event_type      VARCHAR(64) NOT NULL,
    payload         JSONB       NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_at    TIMESTAMPTZ NULL,
    CONSTRAINT uq_outbox_project_sequence UNIQUE (project_id, sequence_number)
);

CREATE INDEX idx_outbox_unpublished
    ON outbox_events (created_at) WHERE published_at IS NULL;

CREATE INDEX idx_outbox_project_sequence
    ON outbox_events (project_id, sequence_number);
