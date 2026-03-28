ALTER TABLE users
    ADD COLUMN platform_role VARCHAR(32) NOT NULL DEFAULT 'USER',
    ADD CONSTRAINT chk_users_platform_role
        CHECK (platform_role IN ('USER', 'PLATFORM_SUPPORT', 'PLATFORM_ADMIN'));

ALTER TABLE users
    ADD COLUMN locked BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE workspaces (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name       VARCHAR(255) NOT NULL,
    status     VARCHAR(32)  NOT NULL DEFAULT 'ACTIVE',
    created_by UUID         NOT NULL REFERENCES users (id),
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT chk_workspaces_status CHECK (status IN ('ACTIVE', 'SUSPENDED'))
);

CREATE TABLE workspace_members (
    workspace_id UUID        NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    user_id      UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    role         VARCHAR(32) NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (workspace_id, user_id),
    CONSTRAINT chk_workspace_members_role
        CHECK (role IN ('WORKSPACE_OWNER', 'WORKSPACE_ADMIN', 'WORKSPACE_MEMBER', 'WORKSPACE_GUEST'))
);

CREATE UNIQUE INDEX uq_workspace_single_owner
    ON workspace_members (workspace_id) WHERE role = 'WORKSPACE_OWNER';

CREATE TABLE workspace_invites (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workspace_id UUID        NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    token_hash  VARCHAR(64)  NOT NULL UNIQUE,
    role        VARCHAR(32)  NOT NULL,
    invited_by  UUID         NOT NULL REFERENCES users (id),
    expires_at  TIMESTAMPTZ  NOT NULL,
    max_uses    INT          NOT NULL DEFAULT 1,
    used_count  INT          NOT NULL DEFAULT 0,
    revoked_at  TIMESTAMPTZ  NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT chk_workspace_invites_role
        CHECK (role IN ('WORKSPACE_ADMIN', 'WORKSPACE_MEMBER', 'WORKSPACE_GUEST'))
);

CREATE TABLE platform_audit_logs (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    actor_id    UUID        NOT NULL REFERENCES users (id),
    action      VARCHAR(64) NOT NULL,
    target_type VARCHAR(64) NOT NULL,
    target_id   UUID        NOT NULL,
    reason      TEXT        NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_platform_audit_logs_created_at ON platform_audit_logs (created_at DESC);
