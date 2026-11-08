-- 보관 기간이 지난 줄을 하나씩 지운다(AgentConversationRetentionWorker) — 대화가 시간으로 끊기지 않아 대화 단위로만 지우면
-- 자주 쓰는 사람의 옛 줄이 남는다(2026-11-09). 지우기가 표 전체를 훑지 않게 만든 때로 찾는다.
CREATE INDEX ai_conversation_messages_created ON ai_conversation_messages (created_at);
