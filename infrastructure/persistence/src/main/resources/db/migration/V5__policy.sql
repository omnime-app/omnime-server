CREATE TABLE policies (
    id           UUID PRIMARY KEY,
    type         VARCHAR(32) NOT NULL,
    version      VARCHAR(32) NOT NULL,
    content      TEXT NOT NULL,
    effective_at TIMESTAMPTZ NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (type, version)
);

CREATE INDEX idx_policies_type_effective_at ON policies(type, effective_at DESC);
