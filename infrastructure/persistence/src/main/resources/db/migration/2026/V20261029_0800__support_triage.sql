-- 문의·신고 분류(기획 2026-10-28). 분류 에이전트가 허락된 종류(쓰는 법·내 상태)에는 바로 답한다 — 그 답에는 관리자가 없다.

-- 답이 어디서 왔나. 자동 답(AUTO)만 answered_by가 비어 있다. 지금까지의 답은 모두 콘솔에서 왔다.
ALTER TABLE inquiries
    ADD COLUMN answered_via VARCHAR(16) CHECK (answered_via IN ('CONSOLE', 'OPS', 'AUTO'));
UPDATE inquiries SET answered_via = 'CONSOLE' WHERE status = 'ANSWERED';

-- "답 세 칸은 함께"를 다시 적는다: 답·답한 때·어디서는 함께 채워지고, 답한 관리자는 자동 답이 아닐 때만 있다.
ALTER TABLE inquiries DROP CONSTRAINT ck_inquiries_answer_is_whole;
ALTER TABLE inquiries
    ADD CONSTRAINT ck_inquiries_answer_is_whole CHECK (
        (status <> 'ANSWERED' AND answer IS NULL AND answered_at IS NULL AND answered_by IS NULL AND answered_via IS NULL)
        OR (status = 'ANSWERED' AND answer IS NOT NULL AND answered_at IS NOT NULL AND answered_via IS NOT NULL
            AND (answered_by IS NOT NULL) = (answered_via <> 'AUTO'))
    );

-- 분류 작업이 집어 간 때와 횟수. 일정 시간 넘게 분류 중이면 다시 집고, 두 번 실패하면 정해진 말로 사람에게 넘긴다.
ALTER TABLE support_cases
    ADD COLUMN triage_started_at TIMESTAMPTZ,
    ADD COLUMN triage_attempts   INT NOT NULL DEFAULT 0;
