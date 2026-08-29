ALTER TABLE schedules
    ADD COLUMN all_day BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN color VARCHAR(16),
    ADD COLUMN source VARCHAR(16) NOT NULL DEFAULT 'MANUAL',
    ADD COLUMN interpretation_id UUID REFERENCES interpretations(id) ON DELETE SET NULL,
    ADD COLUMN recurrence_rule TEXT,
    ADD COLUMN recurrence_end_at TIMESTAMPTZ;

CREATE TABLE schedule_reminders (
    id             UUID PRIMARY KEY,
    schedule_id    UUID NOT NULL REFERENCES schedules(id) ON DELETE CASCADE,
    minutes_before INT NOT NULL,
    UNIQUE (schedule_id, minutes_before)
);
