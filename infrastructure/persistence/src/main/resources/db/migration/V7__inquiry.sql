CREATE TABLE inquiries (
    id            UUID PRIMARY KEY,
    user_id       UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    category      VARCHAR(32) NOT NULL,
    title         VARCHAR(200) NOT NULL,
    content       TEXT NOT NULL,
    contact_email VARCHAR(320),
    status        VARCHAR(16) NOT NULL DEFAULT 'RECEIVED',
    created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_inquiries_user_created_at ON inquiries(user_id, created_at DESC);
