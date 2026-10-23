-- AI 대화의 참여 답 카드(type = 'ANSWER_INVITE', "토요일 러닝 갈게")가 읽은 답 — JOIN·DECLINE. 확신하지 못했으면 비어 있고 카드가
-- 두 버튼을 다 둔다. 대상 모임 일정은 지금 칸(대상·후보 표) 그대로다(설계 plan/2026-10-23/ai-team-actions-server-step1 4-4).
--
-- 새 칸 하나라 기존 행을 건드리지 않는다. 다른 종류에는 차지 않는다.
ALTER TABLE interpretations
    ADD COLUMN proposed_answer VARCHAR(16) NULL,
    ADD CONSTRAINT ck_interpretations_proposed_answer CHECK (
        proposed_answer IS NULL OR (type = 'ANSWER_INVITE' AND proposed_answer IN ('JOIN', 'DECLINE')));
