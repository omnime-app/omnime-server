-- 에이전트가 사람의 확인을 기다리며 남긴 일(확인 카드) — 모임 만들기·고치기, 가입 받기, 멤버 내보내기, 모임 지우기 등. 사람이 누를 때
-- 그 사람의 권한으로 다시 검사하고 실행한다. 모델은 남기기만 하고 실행하지 못한다.
-- payload·summary·result는 모임 이름·초대 주소를 담으니 잠근다. status는 두 번 실행을 막는 조건 갱신(PENDING → RUNNING)에 쓴다.
CREATE TABLE ai_pending_actions (
    id              UUID PRIMARY KEY,
    user_id         UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    conversation_id UUID NOT NULL REFERENCES ai_conversations(id) ON DELETE CASCADE,
    request_id      UUID,
    kind            VARCHAR(40) NOT NULL,
    payload_enc     BYTEA NOT NULL,
    summary_enc     BYTEA NOT NULL,
    status          VARCHAR(12) NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL,
    decided_at      TIMESTAMPTZ,
    result_enc      BYTEA
);
CREATE INDEX ai_pending_actions_user_status ON ai_pending_actions (user_id, status, created_at);
