-- AI 대화(GET /v1/ai-conversation)가 여는 질의 둘: 이 사람의 대화 턴을 어제 0시(사용자 시간대)부터 만든 때만 읽어 지금의 대화가
-- 어디서 시작하는지 정하고(ConversationWindow), 그 시작 이후의 턴을 id 내림차순으로 열한 건 읽는다. 대화 턴의 조건
-- (InterpretationJob#inConversation)은 다시 보낸 것도, 메신저 메시지에서 온 것도 아니고 분석이거나 앱 안에서 보낸 해석이다.
--
-- 이 표에는 user_id로 시작하는 인덱스가 부분 인덱스뿐이라(한도 셈의 charged_at, 기다리는 묶음, 도는 요청) 두 질의는 사용자의 행을
-- 통째로 훑었다. 메신저를 물린 사람은 받은 메시지마다 잡이 하나라 그 대부분이 메신저 행이다. 그래서 턴이 될 수 없는 행(메신저
-- 메시지에서 온 것, 다시 보낸 것)을 부분 조건으로 빼고 (user_id, created_at)으로 둔다 — 두 질의 모두 이틀 안쪽만 범위로 짚고, 그
-- 사이의 행은 몇십 건이라 id 정렬은 그 위에서 한다. 질의가 같은 두 조건을 맨 바깥에 적어 계획기가 이 인덱스를 고를 수 있다.
CREATE INDEX idx_interpretation_jobs_conversation
    ON interpretation_jobs (user_id, created_at)
    WHERE source_message_id IS NULL AND retried_from_job_id IS NULL;
