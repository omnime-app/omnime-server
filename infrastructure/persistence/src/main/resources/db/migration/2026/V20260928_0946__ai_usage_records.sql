-- AI를 부를 때마다 한 줄. 사람별·지시문별로 든 토큰과 비용을 센다 — 한 달 AI 비용 예산이 이 표를 읽는다.
--
-- 지우거나 고치지 않고 쌓기만 한다. 캐시에서 꺼낸 답은 모델을 부르지 않았으므로 여기 없다.
CREATE TABLE ai_usage_records (
    id                  UUID PRIMARY KEY,
    user_id             UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    -- 지시문의 판 이름. 판이 바뀌면 비용이 어디서 늘었는지 이 칸으로 가른다.
    prompt              VARCHAR(64)  NOT NULL,
    -- 실제로 답한 모델. 폴백·라우팅 때문에 설정한 모델과 다를 수 있다.
    model               VARCHAR(128) NOT NULL,
    input_tokens        INTEGER      NOT NULL,
    output_tokens       INTEGER      NOT NULL,
    cached_input_tokens INTEGER      NOT NULL,
    reasoning_tokens    INTEGER      NOT NULL,
    -- 제공자가 알려 준 비용(달러). 알려 주지 않았으면 NULL — 0과 섞이지 않게 비워 둔다.
    cost_usd            NUMERIC(14, 10),
    called_at           TIMESTAMPTZ  NOT NULL
);

-- 예산은 한 사람의 이번 달 합계를 읽는다.
CREATE INDEX idx_ai_usage_records_user_called ON ai_usage_records (user_id, called_at);
