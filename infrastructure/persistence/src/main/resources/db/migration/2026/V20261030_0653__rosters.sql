-- 모임 근무표(설계: 근무표 서버 설계 2026-10-30, PR 1 "뼈대·직접 배정"). 근무 규칙(틀)·근무표·근무할 멤버·특정 날 인원·배정
-- 다섯 표를 더한다. 신청·계산·대안·게시는 다음 PR이 표를 더한다.
--
-- 근무 규칙은 jsonb 한 덩어리다(S5) — 포지션·근무 시간대·필요 인원·근무 조건·짝은 늘 함께 읽고 함께 고친다. 형 검사는 앱 서버가
-- 들어올 때마다 하고(모르는 조건 종류는 막는다), *_version이 덩어리의 판이다. 근무표는 고를 때 틀의 덩어리를 rules로 복사한다 —
-- 틀을 고쳐도 근무표는 그대로다.
--
-- 이름(근무 규칙 이름·근무표 이름)은 사용자가 쓴 글이라 일정처럼 잠가 둔다(*_enc, AES-GCM). 덩어리 안의 포지션·근무 이름은
-- 평문 jsonb다 — 카테고리 이름처럼 역할 이름이다.
--
-- 근무 규칙과 근무표는 지우지 않고 지움 표시만 한다(deleted_at). 모임을 완전 삭제하면 모임에 걸린 다른 표(일정 조율 등)처럼 함께
-- 지워진다. 다듬기 revision의 칸은 칠할 때마다 바뀌는 작업물이라 바로 지운다 — 게시된 revision은 게시 PR이 남긴다.
CREATE TABLE roster_templates (
    id           UUID        PRIMARY KEY,
    team_id      UUID        NOT NULL REFERENCES teams (id) ON DELETE CASCADE,
    -- 이름. 길이(30자)는 앱 서버가 막는다 — 암호문이라 여기서 잴 수 없다.
    name_enc     BYTEA       NOT NULL,
    body         JSONB       NOT NULL,
    body_version INT         NOT NULL CHECK (body_version >= 1),
    -- 만든 사람. FK를 두지 않는다 — 탈퇴해도 모임의 틀은 남는다.
    created_by   UUID        NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL,
    updated_at   TIMESTAMPTZ NOT NULL,
    deleted_at   TIMESTAMPTZ
);

-- 모임의 근무 규칙 목록.
CREATE INDEX idx_roster_templates_team ON roster_templates (team_id, created_at) WHERE deleted_at IS NULL;

CREATE TABLE rosters (
    id                 UUID        PRIMARY KEY,
    team_id            UUID        NOT NULL REFERENCES teams (id) ON DELETE CASCADE,
    -- 이름. 길이(50자)는 앱 서버가 막는다.
    title_enc          BYTEA       NOT NULL,
    -- 시간대 없는 날짜. 근무 시간대의 시각도 그 날짜의 벽시계 시각이다. 기간 상한(62일)은 앱 서버가 설정값으로 막는다.
    start_date         DATE        NOT NULL,
    end_date           DATE        NOT NULL,
    mode               VARCHAR(16) NOT NULL CHECK (mode IN ('DIRECT', 'REQUESTS')),
    -- 계산 중(SOLVING)은 근무표가 아니라 계산 한 번(다음 PR의 표)이 든다.
    status             VARCHAR(16) NOT NULL CHECK (status IN ('DRAFT', 'REQUESTING', 'CHOOSING', 'EDITING', 'PUBLISHED')),
    request_deadline   TIMESTAMPTZ,
    rules              JSONB       NOT NULL,
    rules_version      INT         NOT NULL CHECK (rules_version >= 1),
    -- 어느 틀에서 왔는지(출처만). 틀은 지움 표시만 하므로 비워지는 것은 모임째 지워질 때뿐이다.
    template_id        UUID        REFERENCES roster_templates (id) ON DELETE SET NULL,
    -- 게시된 revision. 다듬기는 늘 published_revision + 1에 쓴다. 게시 전에는 0이다.
    published_revision INT         NOT NULL DEFAULT 0 CHECK (published_revision >= 0),
    created_by         UUID        NOT NULL,
    created_at         TIMESTAMPTZ NOT NULL,
    updated_at         TIMESTAMPTZ NOT NULL,
    deleted_at         TIMESTAMPTZ,
    CONSTRAINT ck_rosters_period CHECK (start_date <= end_date),
    CONSTRAINT ck_rosters_deadline CHECK (mode = 'REQUESTS' OR request_deadline IS NULL)
);

-- 모임의 근무표 목록.
CREATE INDEX idx_rosters_team ON rosters (team_id, start_date DESC) WHERE deleted_at IS NULL;

-- 근무할 멤버. 근무표당 상한(20명, 사람 × 날 수 1,240)은 앱 서버가 근무표 행을 잠그고 센다(설정값, S7).
CREATE TABLE roster_members (
    roster_id       UUID        NOT NULL REFERENCES rosters (id) ON DELETE CASCADE,
    -- 탈퇴 정리로 사용자 행이 지워지면 함께 지워진다(사용자 행에 걸린 다른 표와 같다).
    user_id         UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    -- 할 수 있는 포지션 — 근무 규칙 덩어리 안의 포지션 id.
    position_ids    TEXT[]      NOT NULL DEFAULT '{}',
    -- 이 사람만의 한 주 최대 근무 일수. 비면 근무 조건 그대로.
    weekly_max_days SMALLINT    CHECK (weekly_max_days BETWEEN 0 AND 7),
    joined          VARCHAR(16) NOT NULL CHECK (joined IN ('START', 'ADDED_LATER')),
    added_at        TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (roster_id, user_id)
);

CREATE INDEX idx_roster_members_user ON roster_members (user_id);

-- 특정 날 인원 — 그날 그 근무·포지션만 근무 규칙과 다르게. 0이면 그날 그 칸은 근무가 없다.
CREATE TABLE roster_day_demands (
    roster_id   UUID        NOT NULL REFERENCES rosters (id) ON DELETE CASCADE,
    work_date   DATE        NOT NULL,
    shift_id    VARCHAR(40) NOT NULL,
    -- 포지션 없는 근무 규칙이면 비어 있다.
    position_id VARCHAR(40),
    count       SMALLINT    NOT NULL CHECK (count BETWEEN 0 AND 99)
);

CREATE UNIQUE INDEX uq_roster_day_demands_cell
    ON roster_day_demands (roster_id, work_date, shift_id, COALESCE(position_id, ''));

-- 배정 한 칸(다듬기의 진실). revision으로 게시본과 다듬기를 가른다. 한 사람은 한 날 한 근무에 한 번만 있고, 한 근무 = 한
-- 포지션이다(Q3). 게시 뒤 이어진 모임 일정(schedule_id)은 게시 PR이 더한다.
CREATE TABLE roster_assignments (
    id          UUID        PRIMARY KEY,
    roster_id   UUID        NOT NULL REFERENCES rosters (id) ON DELETE CASCADE,
    revision    INT         NOT NULL CHECK (revision >= 1),
    user_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    work_date   DATE        NOT NULL,
    shift_id    VARCHAR(40) NOT NULL,
    position_id VARCHAR(40),
    origin      VARCHAR(16) NOT NULL CHECK (origin IN ('MANUAL', 'SOLVER')),
    -- 이번만 허용·조건 무시하고 추가. 이 칸이 든 조건 어김은 허용됨으로 보인다.
    waived      BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMPTZ NOT NULL,
    updated_at  TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_roster_assignments_cell UNIQUE (roster_id, revision, user_id, work_date, shift_id)
);

-- 내 근무(게시 뒤), 멤버 빼기.
CREATE INDEX idx_roster_assignments_user ON roster_assignments (user_id, work_date);
