CREATE TABLE schedule_categories (
    id            UUID PRIMARY KEY,
    user_id       UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    name          VARCHAR(10) NOT NULL,
    color         VARCHAR(16) NOT NULL,
    built_in_key  VARCHAR(16),
    sort_order    INT NOT NULL DEFAULT 0,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (user_id, name),
    UNIQUE (user_id, built_in_key)
);
