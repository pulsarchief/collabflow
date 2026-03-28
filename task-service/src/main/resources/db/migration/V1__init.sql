CREATE TABLE IF NOT EXISTS projects (
    id          uuid         NOT NULL DEFAULT gen_random_uuid(),
    name        varchar(255) NOT NULL,
    description varchar(255),
    owner_id    uuid         NOT NULL,
    CONSTRAINT pk_projects PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS tasks (
    id          uuid                     NOT NULL DEFAULT gen_random_uuid(),
    project_id  uuid                     NOT NULL,
    assigned_to uuid,
    title       varchar(255)             NOT NULL,
    description varchar(255),
    status      varchar(255)             NOT NULL,
    updated_at  timestamp with time zone NOT NULL,
    version     bigint                   NOT NULL,
    CONSTRAINT pk_tasks PRIMARY KEY (id),
    CONSTRAINT fk_tasks_project FOREIGN KEY (project_id) REFERENCES projects (id)
);
