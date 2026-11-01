-- 에이전트 턴마다 운영 기록 한 줄(관리 콘솔 리뉴얼 5-3). 콘솔의 Omni 화면이 에이전트별 턴 수·라우팅·지연·비용·실패·도구 거절을 읽는다.
--
-- 대화 글·도구 입력·도구 결과는 담지 않는다 — 누가 맡았고, 얼마나 걸렸고, 무엇을 몇 번 불렀고, 어떻게 끝났나만. 보관은 대화와 같은
-- 30일(ai.conversation.retention), 도구 호출 줄은 7일. 회원이 지워지면 함께 지워진다.
CREATE TABLE agent_turns (
    turn_id        UUID         PRIMARY KEY,
    -- 이 턴을 낳은 요청(해석 작업). 작업이 먼저 지워져도 기록은 남는다 — 외래 키를 걸지 않는다.
    request_id     UUID,
    user_id        UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    channel        TEXT         NOT NULL,
    -- 턴을 맡은 에이전트와 앞문이 그 길을 고른 까닭(정해 둔 낱말만, 사용자 글이 아니다).
    routed_agent   TEXT         NOT NULL,
    route_reason   TEXT         NOT NULL,
    started_at     TIMESTAMPTZ  NOT NULL,
    latency_ms     BIGINT       NOT NULL,
    model_calls    INTEGER      NOT NULL,
    tool_calls     INTEGER      NOT NULL,
    tool_refusals  INTEGER      NOT NULL,
    -- 모델 부르기 비용의 합(달러). 제공자가 한 번이라도 알려 주지 않았으면 cost_known이 거짓이고 값은 아는 것만 더한 것이다.
    cost_usd       NUMERIC(14, 10) NOT NULL,
    cost_known     BOOLEAN      NOT NULL,
    outcome        TEXT         NOT NULL CHECK (outcome IN ('ANSWERED', 'CARD', 'LIMITED', 'TIMED_OUT', 'FAILED')),
    prompt_version TEXT         NOT NULL
);

-- 콘솔은 기간으로 읽고(에이전트별로 묶는다), 보관 정리는 시작 시각으로 지운다.
CREATE INDEX idx_agent_turns_started ON agent_turns (started_at);
CREATE INDEX idx_agent_turns_agent_started ON agent_turns (routed_agent, started_at);
-- 회원이 지워질 때 CASCADE가 훑는다.
CREATE INDEX idx_agent_turns_user ON agent_turns (user_id);

-- 턴 안의 도구 호출 하나하나(7일). 어느 도구가 느린지·거절되는지를 본다.
CREATE TABLE agent_tool_calls (
    id         BIGSERIAL   PRIMARY KEY,
    turn_id    UUID        NOT NULL REFERENCES agent_turns(turn_id) ON DELETE CASCADE,
    seq        INTEGER     NOT NULL,
    agent_key  TEXT        NOT NULL,
    tool       TEXT        NOT NULL,
    outcome    TEXT        NOT NULL,
    latency_ms BIGINT      NOT NULL,
    called_at  TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_agent_tool_calls_turn ON agent_tool_calls (turn_id);
CREATE INDEX idx_agent_tool_calls_called ON agent_tool_calls (called_at);

-- 사용량 장부를 에이전트별·턴별로 가른다. 해석 길·판정기 줄은 비어 있다. 옛 줄은 채우지 않는다(어느 에이전트였는지 모른다).
ALTER TABLE ai_usage_records ADD COLUMN agent_key TEXT;
ALTER TABLE ai_usage_records ADD COLUMN turn_id UUID;
