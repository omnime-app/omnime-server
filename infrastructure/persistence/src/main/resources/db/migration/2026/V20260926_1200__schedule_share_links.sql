-- 일정 초대 링크. 링크·자리·만료는 전부 이 표에서 처리하고 Redis는 쓰지 않는다 — 자리 세기와 참여 추가가 한
-- 트랜잭션이어야 동시에 들어오는 사람이 한도를 넘지 않는다. 동시 참여는 일정 행 잠금(FOR UPDATE)으로 줄 세운다.
--
-- 토큰 원문은 두지 않는다. 찾기는 SHA-256 해시로(DB가 새도 링크를 만들 수 없다), 소유자에게 켜진 링크를 다시
-- 보여 줄 때만 AES-GCM 암호문(token_enc)을 푼다.
CREATE TABLE schedule_share_links (
    id          UUID        PRIMARY KEY,
    schedule_id UUID        NOT NULL REFERENCES schedules(id) ON DELETE CASCADE,
    token_hash  BYTEA       NOT NULL UNIQUE,
    token_enc   BYTEA       NOT NULL,
    role        VARCHAR(16) NOT NULL CHECK (role IN ('EDITOR', 'VIEWER')),
    -- 만든 사람 = 소유자. FK를 두지 않는다 — 탈퇴 정리가 링크를 먼저 끈다.
    created_by  UUID        NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL,
    expires_at  TIMESTAMPTZ NOT NULL,
    revoked_at  TIMESTAMPTZ
);

-- 일정 하나의 켜진 링크(한도 세기·공유 화면).
CREATE INDEX idx_share_links_live ON schedule_share_links (schedule_id, expires_at) WHERE revoked_at IS NULL;

-- 한 사람의 켜진 링크(공유 중인 일정 수 세기·공유 관리).
CREATE INDEX idx_share_links_creator ON schedule_share_links (created_by, expires_at) WHERE revoked_at IS NULL;

-- 끝나거나 꺼진 지 오래된 링크를 치우는 정리가 훑는다.
CREATE INDEX idx_share_links_expires ON schedule_share_links (expires_at);
