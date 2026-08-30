-- 연동한 대화방에서 받아 둔 메시지. 이 단계는 수신과 저장까지이고 AI 해석으로는 아직 넘기지 않는다.
--
-- (connection_id, external_message_id) 유니크가 이 기능의 멱등성이다. 제공자는 응답이 늦거나 실패하면
-- 같은 이벤트를 다시 보내는데, 애플리케이션 검사만으로는 동시에 들어온 두 재전송이 검사를 둘 다
-- 통과한다. 판정은 DB가 한다.
--
-- external_message_id는 제공자 안에서만 유일하므로 connection_id와 함께 묶는다. 같은 방을 두 사용자가
-- 각각 연동하면 같은 메시지가 연동마다 하나씩 저장되고, 그것이 맞다 — 사용자마다 자기 일정으로
-- 해석되어야 한다.
--
-- occurred_at은 제공자가 말하는 발생 시각이고 received_at은 우리에게 닿은 시각이다. 둘을 합치지
-- 않는 이유는 재전송 때문이다. 같은 메시지가 5분 뒤에 다시 와도 발생 시각은 그대로여야 하고, 지연이
-- 얼마였는지는 두 값의 차이로만 보인다.
--
-- body 길이는 제공자가 정한다. 상한을 우리가 정해 두면 긴 메시지 하나가 오는 순간 저장이 실패하고,
-- 사용자는 왜 그 메시지만 빠졌는지 알 수 없다.
--
-- 연동이 사라지면 그 메시지도 함께 지운다. 사용자가 연동을 끊는 것은 "이 계정에서 더 이상 아무것도
-- 가져가지 말라"는 뜻이고, 이미 가져온 것만 남겨 두는 것은 그 뜻에 어긋난다.
CREATE TABLE integration_received_messages (
    id                  UUID PRIMARY KEY,
    connection_id       UUID NOT NULL REFERENCES integration_connections(id) ON DELETE CASCADE,
    external_room_id    VARCHAR(255) NOT NULL,
    external_message_id VARCHAR(255) NOT NULL,
    body                TEXT NOT NULL,
    occurred_at         TIMESTAMPTZ NOT NULL,
    received_at         TIMESTAMPTZ NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (connection_id, external_message_id)
);

-- 방 하나의 최근 메시지를 시간순으로 읽는 것이 다음 단계(해석 대상 고르기)의 접근 방식이다.
CREATE INDEX idx_integration_received_messages_room
    ON integration_received_messages(connection_id, external_room_id, occurred_at);

-- 웹훅으로 들어온 이벤트는 로그인 토큰 없이 도착하고, 주인을 되찾는 열쇠는 제공자 쪽 계정뿐이다.
-- 기존 유니크 제약은 (user_id, provider_key, external_account_id)라 user_id가 선두여서 이 조회에
-- 쓰이지 못한다. 메시지 하나마다 도는 조회이므로 인덱스 없이 두면 연동 수에 비례해 느려진다.
CREATE INDEX idx_integration_connections_provider_account
    ON integration_connections(provider_key, external_account_id);
