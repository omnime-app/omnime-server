-- 모임(설계: 모임 서버 상세 설계 2026-10-03). 모임·팀원·초대·가입 신청·못 들어오는 사람 다섯 표를 더한다.
--
-- 팀장은 teams에 적지 않는다 — team_members.role이 하나뿐인 출처이고, 부분 고유 색인이 팀장을 늘 한 명으로 지킨다.
-- 동시에 들어오는 사람은 사용자 잠금(pg_advisory_xact_lock, 내 모임 수)과 모임 행 잠금(FOR UPDATE, 팀원 수)으로 줄 세운다.
-- 잠금 순서는 늘 사용자 → 모임이다.
CREATE TABLE teams (
    id                  UUID        PRIMARY KEY,
    -- 이름·설명은 사용자가 쓴 글이라 일정 제목처럼 잠가 둔다(AES-GCM). 평문 칸은 없다.
    name_enc            BYTEA       NOT NULL,
    description_enc     BYTEA,
    -- 대표 사진. 올린 사람의 자산이 지워지면 사진만 빠진다.
    image_asset_id      UUID        REFERENCES assets (id) ON DELETE SET NULL,
    color               VARCHAR(16) NOT NULL,
    -- 지금은 저장만 한다. 나중에 발견 피드가 공개 모임을 추천할 때 쓴다.
    visibility          VARCHAR(16) NOT NULL DEFAULT 'PRIVATE' CHECK (visibility IN ('PRIVATE', 'PUBLIC')),
    join_policy         VARCHAR(16) NOT NULL DEFAULT 'APPROVAL' CHECK (join_policy IN ('AUTO', 'APPROVAL')),
    ends_at             TIMESTAMPTZ,
    end_policy          VARCHAR(16) CHECK (end_policy IN ('ARCHIVE', 'DELETE')),
    status              VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'ARCHIVED', 'PENDING_DELETE')),
    -- 끝남이 된 시각. 삭제 대기에서 되살릴 때 돌아갈 상태가 이것으로 갈린다.
    archived_at         TIMESTAMPTZ,
    delete_requested_at TIMESTAMPTZ,
    -- 완전 삭제할 시각 = 삭제 요청 + 7일.
    purge_at            TIMESTAMPTZ,
    created_at          TIMESTAMPTZ NOT NULL,
    updated_at          TIMESTAMPTZ NOT NULL,
    version             BIGINT      NOT NULL DEFAULT 0,
    -- 끝나는 날과 끝나면은 둘 다 있거나 둘 다 없다.
    CONSTRAINT ck_teams_end CHECK ((ends_at IS NULL) = (end_policy IS NULL)),
    -- 삭제 대기면 언제 완전 삭제할지가 있고, 아니면 없다.
    CONSTRAINT ck_teams_purge CHECK ((status = 'PENDING_DELETE') = (purge_at IS NOT NULL AND delete_requested_at IS NOT NULL))
);

-- 끝나는 날이 된 모임 찾기, 완전 삭제할 모임 찾기(정기 작업).
CREATE INDEX idx_teams_status_ends ON teams (status, ends_at);
CREATE INDEX idx_teams_status_purge ON teams (status, purge_at);

-- 팀원. 팀장도 여기 있다(일정 공유의 멤버 표와 다른 점).
CREATE TABLE team_members (
    team_id           UUID        NOT NULL REFERENCES teams (id) ON DELETE CASCADE,
    user_id           UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    role              VARCHAR(16) NOT NULL CHECK (role IN ('OWNER', 'MEMBER')),
    joined_at         TIMESTAMPTZ NOT NULL,
    -- 어느 회차 초대로 들어왔나. 직접 만든 팀장은 비어 있다.
    joined_generation INT,
    PRIMARY KEY (team_id, user_id)
);

-- 팀장은 늘 한 명. 팀장 넘기기는 먼저 내리고 나중에 올린다.
CREATE UNIQUE INDEX uq_team_members_owner ON team_members (team_id) WHERE role = 'OWNER';

-- 내 모임 목록, 내 모임 수 세기.
CREATE INDEX idx_team_members_user ON team_members (user_id);

-- 초대. 모임마다 한 행이다 — "새 초대 만들기"는 같은 행에서 토큰·코드를 새로 뽑고 회차를 올린다. 행을 지우는 일은 모임이
-- 지워질 때뿐이라 청소 작업이 없다.
--
-- 토큰(32바이트 무작위)은 SHA-256 해시로 찾고, 6자리 코드는 경우의 수가 적어 서버 비밀키 HMAC으로 찾는다. 원문은 팀장에게
-- 다시 보여 줄 때만 AES-GCM 암호문(*_enc)을 푼다.
CREATE TABLE team_invites (
    team_id    UUID        PRIMARY KEY REFERENCES teams (id) ON DELETE CASCADE,
    generation INT         NOT NULL CHECK (generation >= 1),
    token_hash BYTEA       NOT NULL UNIQUE,
    token_enc  BYTEA       NOT NULL,
    code_hash  BYTEA       NOT NULL UNIQUE,
    code_enc   BYTEA       NOT NULL,
    -- 만든 사람 = 그때의 팀장. FK를 두지 않는다 — 탈퇴해도 기록은 남는다.
    issued_by  UUID        NOT NULL,
    issued_at  TIMESTAMPTZ NOT NULL,
    -- 늘 issued_at + 7일. 고를 수 없다.
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    CONSTRAINT ck_team_invites_expiry CHECK (expires_at > issued_at)
);

-- 가입 신청. 기다리는 신청은 신청한 사람의 모임 수에 든다(모임이 진행 중일 때).
CREATE TABLE team_join_requests (
    id                UUID        PRIMARY KEY,
    team_id           UUID        NOT NULL REFERENCES teams (id) ON DELETE CASCADE,
    user_id           UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    -- 어느 회차 초대로 신청했나. 거절하면 그 회차를 막는다.
    invite_generation INT         NOT NULL,
    status            VARCHAR(16) NOT NULL CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED', 'CANCELED')),
    created_at        TIMESTAMPTZ NOT NULL,
    decided_at        TIMESTAMPTZ,
    -- 받거나 거절한 팀장, 취소한 본인. FK를 두지 않는다.
    decided_by        UUID,
    CONSTRAINT ck_team_join_requests_decided CHECK ((status = 'PENDING') = (decided_at IS NULL))
);

-- 한 사람이 한 모임에 기다리는 신청은 하나. 팀장의 신청 목록도 이 색인으로 찾는다.
CREATE UNIQUE INDEX uq_team_join_requests_pending ON team_join_requests (team_id, user_id) WHERE status = 'PENDING';

-- 내 기다리는 신청(내 모임 수 세기).
CREATE INDEX idx_team_join_requests_user_pending ON team_join_requests (user_id) WHERE status = 'PENDING';

-- 그 회차 초대로는 못 들어오는 사람 — 내보내졌거나 가입이 거절됐다. 그 사람이 쓴 회차와 그때의 회차를 적는다. 팀장이 새
-- 초대를 만들면(회차가 오르면) 그것으로는 들어올 수 있다.
CREATE TABLE team_invite_denials (
    team_id    UUID        NOT NULL REFERENCES teams (id) ON DELETE CASCADE,
    user_id    UUID        NOT NULL,
    generation INT         NOT NULL,
    reason     VARCHAR(16) NOT NULL CHECK (reason IN ('KICKED', 'DECLINED')),
    created_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (team_id, user_id, generation)
);
