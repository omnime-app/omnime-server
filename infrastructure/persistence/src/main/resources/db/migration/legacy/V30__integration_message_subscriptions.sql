-- "이 방의 메시지를 우리에게 보내라"고 제공자에게 걸어 둔 등록.
--
-- 모든 제공자가 행을 만들지는 않는다. 방마다 등록이 필요한 제공자만 여기에 남고, 설치 단위로 이미
-- 모든 메시지를 보내 주는 제공자는 우리가 등록할 것이 없어 행이 생기지 않는다. 빈 것은 오류가 아니라
-- "구독한다"가 이미 참이라는 뜻이다.
--
-- provider_key 컬럼을 두지 않는다. 연동 행이 이미 갖고 있어 조인 한 번이면 되고, 두면 같은 사실의
-- 출처가 둘이 되어 어긋날 수 있다. integration_rooms와 같은 이유다.
--
-- secret은 등록할 때 우리가 만들어 제공자에게 넘긴 값이고, 그 제공자가 보낸 이벤트의 서명을 검증하는
-- 열쇠다. 연동 토큰과 같은 이유로 AES-256-GCM으로 암호화해 넣는다 — 이 값이 새면 아무나 우리 수신
-- 엔드포인트에 그 방의 가짜 메시지를 넣을 수 있다. IV는 암호문마다 새로 만들어 함께 저장한다.
--
-- status는 제공자가 전달 실패를 이유로 구독을 꺼 버린 상태를 담는다. 우리가 다시 켤 수 없고 새로
-- 등록해야 하므로, 행을 지우지 않고 상태만 뒤집는다 — 지우면 사용자가 그 방을 여전히 골라 두었다는
-- 사실만 남고 왜 메시지가 오지 않는지 설명할 것이 없다.
--
-- 연동이 사라지면 그 구독은 아무 의미가 없으므로 함께 지운다.
CREATE TABLE integration_message_subscriptions (
    id                       UUID PRIMARY KEY,
    connection_id            UUID NOT NULL REFERENCES integration_connections(id) ON DELETE CASCADE,
    external_room_id         VARCHAR(255) NOT NULL,
    external_subscription_id VARCHAR(255) NOT NULL,
    secret                   BYTEA NOT NULL,
    secret_iv                BYTEA NOT NULL,
    status                   VARCHAR(32) NOT NULL,
    created_at               TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at               TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    -- 한 연동에서 같은 방에 등록이 둘이면 메시지 하나가 두 번 배달된다. 저장은 수신 테이블의 유니크
    -- 제약이 막지만 본문 조회는 두 번 나므로 여기서 함께 막는다.
    UNIQUE (connection_id, external_room_id),
    -- 이벤트가 서명 검증에 쓸 비밀값을 되찾는 유일한 열쇠다. 유일하지 않으면 어느 비밀값으로
    -- 검증해야 하는지 정할 수 없다.
    UNIQUE (external_subscription_id)
);
