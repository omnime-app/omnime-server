-- 새 글을 알려 주는 푸시가 없는 연동(네이버 밴드)을 서버가 주기적으로 읽는다. 고른 방마다 차례를 두고,
-- 본 글의 지문으로 새 글·고친 글을 가르고, 읽어 온 글은 선별 대기열에 싣기 전까지 보낼 상자에 둔다.
--
-- 방을 가리키는 키가 integration_rooms.id가 아니라 (connection_id, external_room_id)인 이유: 방 선택은
-- 통째로 지우고 다시 넣는다. 그 id에 매달면 선택을 저장할 때마다 차례와 지문이 사라져 고르고 있던 방까지
-- 처음 보는 방이 된다. 뺀 방의 행은 앱이 선택을 바꿀 때 지운다(ReplaceIntegrationRooms).

-- 고른 방 하나의 차례. 처음 읽을 때 만들어진다.
CREATE TABLE integration_poll_rooms (
    connection_id    UUID NOT NULL REFERENCES integration_connections(id) ON DELETE CASCADE,
    external_room_id VARCHAR(255) NOT NULL,
    -- 마지막으로 끝까지 읽은 때. 비어 있으면 아직 한 번도 읽지 않은 방이다 — 그때는 글을 싣지 않고 지문만 적는다.
    last_polled_at   TIMESTAMPTZ,
    -- 다음 차례. 성공하면 요금제 간격 뒤, 실패하면 물러선 만큼 뒤.
    next_poll_at     TIMESTAMPTZ NOT NULL,
    failures         INT NOT NULL DEFAULT 0,
    -- 읽는 중이라는 표시. 이 시각이 지나기 전에는 다른 서버·다음 회차가 집지 않는다.
    claimed_until    TIMESTAMPTZ,
    PRIMARY KEY (connection_id, external_room_id)
);

CREATE INDEX idx_integration_poll_rooms_due ON integration_poll_rooms (next_poll_at);

-- 방에서 본 글의 본문 지문. 글을 통째로 들고 있지 않고 SHA-256만 남긴다.
CREATE TABLE integration_poll_seen_posts (
    connection_id    UUID NOT NULL,
    external_room_id VARCHAR(255) NOT NULL,
    external_post_id VARCHAR(255) NOT NULL,
    fingerprint      CHAR(64) NOT NULL,
    -- 마지막으로 목록에서 본 때. 오래 본 적 없는 글의 지문은 지운다(integration.poll.seen-retention).
    seen_at          TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (connection_id, external_room_id, external_post_id),
    FOREIGN KEY (connection_id, external_room_id)
        REFERENCES integration_poll_rooms (connection_id, external_room_id) ON DELETE CASCADE
);

CREATE INDEX idx_integration_poll_seen_posts_seen_at ON integration_poll_seen_posts (seen_at);

-- 읽어 왔지만 아직 선별 대기열에 싣지 않은 글. 실으면 곧바로 지운다 — 선별을 거치지 않은 남의 글이라
-- 머무는 시간은 다음 싣기(1분)까지이고, 그동안에도 본문은 잠가 둔다.
CREATE TABLE integration_poll_outbox (
    id                  UUID PRIMARY KEY,
    connection_id       UUID NOT NULL,
    external_room_id    VARCHAR(255) NOT NULL,
    -- 글 id#지문 앞 16자. 수신 저장과 같은 유니크라 같은 글의 같은 판을 두 번 담지 않는다.
    external_message_id VARCHAR(255) NOT NULL,
    body_enc            BYTEA NOT NULL,
    occurred_at         TIMESTAMPTZ NOT NULL,
    fetched_at          TIMESTAMPTZ NOT NULL,
    UNIQUE (connection_id, external_message_id),
    FOREIGN KEY (connection_id, external_room_id)
        REFERENCES integration_poll_rooms (connection_id, external_room_id) ON DELETE CASCADE
);

CREATE INDEX idx_integration_poll_outbox_fetched_at ON integration_poll_outbox (fetched_at);
