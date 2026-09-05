-- 앱이 보내는 행동 이벤트 원장.
--
-- **앱은 이미 이것을 보내고 있었다.** `POST /v1/events`로 배치가 올라오는데 서버에는 그 경로의 POST가
-- 없어 전부 405로 버려졌다. 퍼널 화면이 비어 있던 것은 집계가 없어서가 아니라 원장이 없어서다.
--
-- `client_event_id`가 멱등키다. 클라이언트 버퍼는 유실보다 중복을 택해서, 전송이 실패하면 같은 배치를
-- 큐 앞에 되돌려 놓고 다시 보낸다 — 같은 이벤트가 두 번 이상 도착하는 것이 정상 경로다. 접는 자리는
-- 여기이고, 유니크 제약 하나가 그 일을 한다.
--
-- id가 v7인 이유는 이 표가 append-only로 가장 빠르게 자라기 때문이다. 무작위 v4를 쓰면 삽입이
-- B-tree 사방으로 흩어져 인덱스가 조각난다.
CREATE TABLE analytics_events (
    id              UUID        PRIMARY KEY,
    client_event_id UUID        NOT NULL UNIQUE,
    user_id         UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    name            VARCHAR(100) NOT NULL,
    -- 기기 시각과 서버 시각을 둘 다 남긴다. 시계가 틀린 기기를 나중에 가려내려면 둘이 함께 있어야
    -- 하고, 그때 무엇을 믿을지는 읽는 쪽이 정한다.
    occurred_at     TIMESTAMPTZ NOT NULL,
    received_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    -- 로그인 전 세션을 사후에 사람에게 잇기 위한 값. 기기 키체인에 있어 재설치를 넘어 남는다.
    anonymous_id    VARCHAR(100),
    session_id      UUID,
    -- 문자열·숫자·불리언만 담긴다. 중첩을 허용하지 않는 규칙은 도메인(AnalyticsProps)이 지킨다 —
    -- 여기가 개인정보가 새는 가장 쉬운 길이고, 한 번 새면 되돌릴 수 없다.
    props           JSONB       NOT NULL DEFAULT '{}'::JSONB,
    app_version     VARCHAR(32),
    os_version      VARCHAR(32),
    locale          VARCHAR(32),
    timezone        VARCHAR(64)
);

-- 퍼널은 "이 이름의 이벤트가 이 기간에 몇 건"을 단계마다 묻는다.
CREATE INDEX idx_analytics_events_name_occurred ON analytics_events(name, occurred_at);

-- 같은 질문을 사람 수로 다시 묻는다. 스무 명이 한 번씩 누른 것과 한 명이 스무 번 누른 것은 전혀
-- 다른 이야기이고, 이탈은 언제나 사람 수로 읽는다.
CREATE INDEX idx_analytics_events_user_occurred ON analytics_events(user_id, occurred_at);
