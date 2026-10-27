-- 서버가 닫은 확인 카드의 까닭(2026-10-28 점검 C). 상태는 거절(DECLINED)과 같다 — 앱은 모르는 상태를 기다림으로 읽는다.
-- closed_reason: SUPERSEDED(같은 대상의 새 카드) · SIBLING_DONE(같은 대상의 다른 카드를 실행) · CANNOT_SUCCEED(다시 눌러도 안 될 실패).
-- closed_by_request_id: 새 카드를 낸 턴 — 그 턴이 "앞 카드를 닫았어요"를 그린다. closed_message: 실패의 한 줄(서버가 정한 글, 사람의 글이 아니다).
ALTER TABLE ai_pending_actions
    ADD COLUMN closed_reason VARCHAR(20),
    ADD COLUMN closed_by_request_id UUID,
    ADD COLUMN closed_message VARCHAR(200);
CREATE INDEX ai_pending_actions_closed_by ON ai_pending_actions (user_id, closed_by_request_id)
    WHERE closed_by_request_id IS NOT NULL;
