-- 운영 채널에 올린 건의 메시지 자리. 한 건은 한 번만 올린다 — 집는 순간 시도를 적고(ops_post_attempted_at), 실패해도 다시 올리지
-- 않는다(같은 알림 두 번 금지). 올리지 못한 건(시도했는데 자리가 없는 건)은 콘솔 목록에서 보인다.
ALTER TABLE support_cases
    ADD COLUMN ops_message_ref        VARCHAR(64),
    ADD COLUMN ops_post_attempted_at  TIMESTAMPTZ,
    ADD CONSTRAINT ck_support_cases_ops_posted CHECK (ops_message_ref IS NULL OR ops_post_attempted_at IS NOT NULL);

-- 아직 올리지 않은 기다림 건을 집는 줄.
CREATE INDEX idx_support_cases_unposted ON support_cases (created_at) WHERE state = 'AWAITING' AND ops_post_attempted_at IS NULL;
