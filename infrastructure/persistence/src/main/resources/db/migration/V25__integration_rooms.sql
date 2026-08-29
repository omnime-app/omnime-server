-- 사용자가 고른 대화방. 목록 자체는 제공자가 소유하고 우리는 선택만 들고 있다.
--
-- provider_key 컬럼을 두지 않는다. 연동 행이 이미 갖고 있어 조인 한 번이면 되고, 두면 같은 사실의
-- 출처가 둘이 되어 어긋날 수 있다.
--
-- 이름을 함께 저장하는 이유는 "고른 방"을 보여주려고 매번 제공자에게 목록을 묻지 않기 위해서다.
-- 제공자 쪽에서 이름이 바뀌면 다음 목록 조회 때 맞춰 넣는다.
--
-- 연동이 사라지면 그 선택은 아무 의미가 없으므로 함께 지운다.
CREATE TABLE integration_rooms (
    id               UUID PRIMARY KEY,
    connection_id    UUID NOT NULL REFERENCES integration_connections(id) ON DELETE CASCADE,
    external_room_id VARCHAR(255) NOT NULL,
    -- 방 제목의 길이는 제공자가 정한다. 상한을 우리가 정해 두면 긴 제목의 방을 고르는 순간 저장이
    -- 실패하고, 사용자는 왜 그 방만 안 되는지 알 수 없다.
    name             TEXT NOT NULL,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    -- 한 연동에서 같은 방을 두 번 고를 수 없다. 이 제약이 connection_id 선두 인덱스도 함께 만든다.
    UNIQUE (connection_id, external_room_id)
);
