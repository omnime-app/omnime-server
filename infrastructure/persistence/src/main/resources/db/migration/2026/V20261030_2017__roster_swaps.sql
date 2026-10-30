-- 근무 바꾸기(설계: 근무 바꾸기 서버 설계 2026-10-30, PR 1 "뼈대"). 요청·걸린 칸·대신할 사람 찾기의 물은 사람 세 표를 더하고, 게시된 칸에
-- 근무 바꾸기로 바뀐 칸 표시를 더한다.
--
-- roster_swaps            요청 하나 — 종류(맞교환·넘기기·대신할 사람 찾기)와 상태 기계. 닫힌 요청도 지우지 않는다(W3) — 근무표 전체 보기의
--                         "바뀐 칸" 설명이 여기서 온다. 하고 싶은 말은 사용자가 쓴 글이라 잠근다. 만들 때의 모임장 승인 여부(owner_approval)와
--                         마감(deadline = 걸린 칸 중 가장 이른 근무 시작 − 바꿀 수 있는 때)을 제 줄에 적는다 — 근무 규칙의 "근무 바꾸기"
--                         묶음을 고쳐도 열린 요청은 그대로다(W2). 상태 바꾸기는 근무표 행을 잠근 뒤 WHERE status = …의 조건부 쓰기다.
-- roster_swap_cells       걸린 칸(바꾸기 전 값). 수락·승인·반영 때 게시된 칸이 이것과 다르면 요청을 STALE로 닫는다. is_open은 요청이 열려
--                         있는(PENDING_*) 동안만 참이고 닫히거나 반영되면 같은 쓰기에서 내린다 — 그 위의 부분 고유 색인이 "한 근무에 열린 요청
--                         하나"(W4)를 DB에서도 막는다(요청 상태는 다른 표에 있어 색인 조건에 쓸 수 없다).
-- roster_swap_invitees    대신할 사람 찾기의 물은 사람 — 물을 때의 후보를 그대로 적는다(다음 PR이 쓴다).
-- roster_assignments.swap_id
--                         근무 바꾸기로 바뀐 게시 칸의 요청. 게시된 표가 테두리와 설명(언제·누구와·무엇)을 그린다. 그대로인 칸은 다음 revision으로
--                         표시를 옮긴다.
--
-- 사용자 행이 탈퇴 정리로 지워지면 그 사람의 줄은 함께 지워진다(사용자 행에 걸린 다른 근무표 표와 같다). 승인한 모임장(decided_by)은 FK를 두지
-- 않는다 — 탈퇴해도 기록은 남는다.
CREATE TABLE roster_swaps (
    id               UUID        PRIMARY KEY,
    roster_id        UUID        NOT NULL REFERENCES rosters (id) ON DELETE CASCADE,
    kind             VARCHAR(16) NOT NULL CHECK (kind IN ('SWAP', 'GIVE', 'OPEN_CALL')),
    requester_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    -- 맞교환·넘기기의 상대. 대신할 사람 찾기는 맡은 사람이 생기기 전까지 비어 있다.
    target_id        UUID        REFERENCES users (id) ON DELETE CASCADE,
    status           VARCHAR(20) NOT NULL CHECK (status IN ('PENDING_ACCEPT', 'PENDING_APPROVAL', 'APPLIED', 'DECLINED',
                                                            'REJECTED', 'CANCELLED', 'EXPIRED', 'STALE')),
    -- 하고 싶은 말. 길이(200자)는 앱 서버가 막는다 — 암호문이라 여기서 잴 수 없다.
    message_enc      BYTEA,
    deadline         TIMESTAMPTZ NOT NULL,
    owner_approval   BOOLEAN     NOT NULL,
    -- 모임장이 조건을 어기는 것을 알고 승인했다(Q3).
    forced           BOOLEAN     NOT NULL DEFAULT FALSE,
    accepted_at      TIMESTAMPTZ,
    decided_by       UUID,
    decided_at       TIMESTAMPTZ,
    applied_revision INT         CHECK (applied_revision >= 1),
    -- 반영할 때 모임장의 초안에서 같은 칸을 이미 다르게 고쳐 초안을 그대로 뒀다(W1).
    draft_kept       BOOLEAN     NOT NULL DEFAULT FALSE,
    -- STALE의 까닭 — 기록이다(앱에 내보내지 않는다).
    closed_reason    VARCHAR(20) CHECK (closed_reason IN ('CELLS_CHANGED', 'MEMBER_LEFT', 'PAIR_BLOCKED', 'ROSTER_DELETED')),
    created_at       TIMESTAMPTZ NOT NULL,
    updated_at       TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_roster_swaps_target CHECK (kind = 'OPEN_CALL' OR target_id IS NOT NULL),
    CONSTRAINT ck_roster_swaps_applied CHECK ((status = 'APPLIED') = (applied_revision IS NOT NULL))
);

-- 근무표의 요청 목록·승인 대기 수.
CREATE INDEX idx_roster_swaps_roster ON roster_swaps (roster_id, status, created_at);

CREATE TABLE roster_swap_cells (
    swap_id     UUID        NOT NULL REFERENCES roster_swaps (id) ON DELETE CASCADE,
    roster_id   UUID        NOT NULL REFERENCES rosters (id) ON DELETE CASCADE,
    side        VARCHAR(8)  NOT NULL CHECK (side IN ('FROM', 'TO')),
    user_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    work_date   DATE        NOT NULL,
    shift_id    VARCHAR(40) NOT NULL,
    -- 포지션 없는 근무 규칙이면 비어 있다.
    position_id VARCHAR(40),
    is_open     BOOLEAN     NOT NULL DEFAULT TRUE,
    PRIMARY KEY (swap_id, side)
);

-- 한 근무에 열린 요청 하나(W4).
CREATE UNIQUE INDEX uq_roster_swap_cells_open
    ON roster_swap_cells (roster_id, user_id, work_date, shift_id) WHERE is_open;

CREATE TABLE roster_swap_invitees (
    swap_id     UUID        NOT NULL REFERENCES roster_swaps (id) ON DELETE CASCADE,
    user_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    answer      VARCHAR(16) NOT NULL DEFAULT 'NONE' CHECK (answer IN ('NONE', 'DECLINED')),
    answered_at TIMESTAMPTZ,
    PRIMARY KEY (swap_id, user_id)
);

ALTER TABLE roster_assignments
    ADD COLUMN swap_id UUID REFERENCES roster_swaps (id) ON DELETE SET NULL;
