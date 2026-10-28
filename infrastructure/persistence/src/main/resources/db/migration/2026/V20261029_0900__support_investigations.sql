-- 문의·신고 조사(기획 2026-10-28). 운영자가 [조사]를 누르면 조사 에이전트가 근거를 모으고, 결과는 운영 채널 스레드와 여기에 남는다.
-- 조사 결과의 글은 사용자에게 가지 않는다. 확인된 것은 모두 근거 번호를 달고 있다(추론하지 않는다).
CREATE TABLE support_investigations (
    id         UUID        PRIMARY KEY,
    case_id    UUID        NOT NULL REFERENCES support_cases (id) ON DELETE CASCADE,
    outcome    VARCHAR(16) NOT NULL CHECK (outcome IN ('CONFIRMED', 'INCONCLUSIVE')),
    guidance   VARCHAR(32) NOT NULL,
    -- 확인된 것·확인하지 못한 것·근거(가린 글). 콘솔이 그대로 보인다.
    result     JSONB       NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_support_investigations_case ON support_investigations (case_id, created_at);

-- 조사 작업이 집어 간 때. 일정 시간 넘게 조사 중이면 다시 집는다.
ALTER TABLE support_cases ADD COLUMN investigation_started_at TIMESTAMPTZ;
