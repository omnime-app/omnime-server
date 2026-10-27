-- 에이전트 대화. 지금의 "앞 턴 글 덩어리"(interpretation_job_earlier)를 대신할 자리다 — 옛 해석 길을 걷어 낼 때 그 표를 지운다.
--
-- 1) ai_conversations: 한 사람의 대화 하나. 같은 날이거나 마지막 말에서 한 시간 안이면 이어 간다(OpenConversation).
--    channel은 들어온 길(APP·ANALYSIS·MESSENGER·EXTERNAL_MCP) — 길마다 대화가 따로다.
CREATE TABLE ai_conversations (
    id              UUID PRIMARY KEY,
    user_id         UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    channel         VARCHAR(20) NOT NULL,
    started_at      TIMESTAMPTZ NOT NULL,
    last_message_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX ai_conversations_user_latest ON ai_conversations (user_id, channel, last_message_at DESC);
CREATE INDEX ai_conversations_last_message ON ai_conversations (last_message_at);

-- 2) ai_conversation_messages: 대화의 줄. 모델 말·도구 호출·도구 결과를 그대로 남긴다 — 모델은 기억이 없어 다음 요청 때 그대로
--    다시 보낸다. 본문과 도구 호출은 일정 내용을 담으니 잠근다(_enc). role·tool_call_id·agent_key는 질의와 짝 맞추기에 쓰여 평문이다.
CREATE TABLE ai_conversation_messages (
    id              UUID PRIMARY KEY,
    conversation_id UUID NOT NULL REFERENCES ai_conversations(id) ON DELETE CASCADE,
    seq             INTEGER NOT NULL,
    role            VARCHAR(12) NOT NULL,
    agent_key       VARCHAR(40) NOT NULL,
    tool_call_id    VARCHAR(120),
    content_enc     BYTEA NOT NULL,
    tool_calls_enc  BYTEA,
    created_at      TIMESTAMPTZ NOT NULL,
    UNIQUE (conversation_id, seq)
);

-- 3) ai_conversation_refs: 모델에게 준 짧은 참조(s1, t2)와 실제 id의 짝. 서버가 그 대화에 내준 참조만 풀린다 — 주인은
--    ai_conversations.user_id로 본다. 가리킨 것이 지워져도 짝은 남는다(참조하지 않는다). 쓸 때마다 볼 수 있는지 다시 묻기 때문이다.
CREATE TABLE ai_conversation_refs (
    conversation_id UUID NOT NULL REFERENCES ai_conversations(id) ON DELETE CASCADE,
    ref             VARCHAR(16) NOT NULL,
    kind            VARCHAR(32) NOT NULL,
    entity_id       UUID NOT NULL,
    PRIMARY KEY (conversation_id, ref),
    UNIQUE (conversation_id, kind, entity_id)
);
