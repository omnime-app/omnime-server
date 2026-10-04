-- 모임 일정(설계: 모임 일정 서버 상세 설계 2026-10-03, 묶음 ②). 일정 표에 "어느 모임" 칸 넷을 더하고, 모임 일정 응답과 회차별
-- 빠짐 두 표를 더한다. 참여자는 기존 일정 멤버(schedule_members)로 둔다.

-- 모임 일정이면 그 모임. 완전 삭제는 일정을 먼저 지우지만, 빠뜨려도 CASCADE가 받는다.
ALTER TABLE schedules
    ADD COLUMN team_id         UUID        REFERENCES teams (id) ON DELETE CASCADE,
    -- 누구에게: 팀원 모두 / 고른 팀원.
    ADD COLUMN team_audience   VARCHAR(16) CHECK (team_audience IN ('ALL', 'SELECTED')),
    -- 신청 받기. ALL이면 늘 TRUE, SELECTED면 고른 값.
    ADD COLUMN team_apply_open BOOLEAN,
    -- 모임이 삭제 대기에 들어간 때. 채워져 있으면 모두의 캘린더·목록에서 빠진다. 되살리면 비운다. 조인 대신 칸으로 둔 이유는
    -- 캘린더 쿼리마다 teams를 조인하면 (user_id, start_at) 색인 경로가 흔들려서다.
    ADD COLUMN team_hidden_at  TIMESTAMPTZ,
    -- 모임 일정이 아니면 모임 칸은 모두 비어 있다.
    ADD CONSTRAINT ck_schedules_team_fields CHECK (
        team_id IS NOT NULL
        OR (team_audience IS NULL AND team_apply_open IS NULL AND team_hidden_at IS NULL)),
    -- 모임 일정이면 누구에게와 신청 받기가 정해져 있다.
    ADD CONSTRAINT ck_schedules_team_required CHECK (
        team_id IS NULL OR (team_audience IS NOT NULL AND team_apply_open IS NOT NULL)),
    -- 팀원 모두에게 보낸 일정은 늘 신청을 받는다(뒤에 들어온 팀원이 신청할 길).
    ADD CONSTRAINT ck_schedules_team_all_apply_open CHECK (team_audience <> 'ALL' OR team_apply_open),
    -- 모임 일정에는 종류가 없다 — 만든 사람에게도.
    ADD CONSTRAINT ck_schedules_team_no_category CHECK (team_id IS NULL OR category_id IS NULL),
    -- 모임 일정의 색은 모임 색이다. 일정 칸에는 적지 않는다(지금 모임 일정이 하나도 없어 기존 행은 모두 통과한다).
    ADD CONSTRAINT ck_schedules_team_no_color CHECK (team_id IS NULL OR color IS NULL);

-- 모임 일정 목록·앞으로 일정 찾기.
CREATE INDEX idx_schedules_team_start ON schedules (team_id, start_at) WHERE team_id IS NOT NULL;

-- 모임 일정 응답. 참여 요청(INVITE, 만든 사람 → 팀원) · 참여 신청(APPLY, 팀원 → 만든 사람) · 다시 묻기(RECONFIRM, 날짜·시간이
-- 바뀜)를 한 표에 둔다.
CREATE TABLE team_schedule_requests (
    id              UUID        PRIMARY KEY,
    schedule_id     UUID        NOT NULL REFERENCES schedules (id) ON DELETE CASCADE,
    user_id         UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    kind            VARCHAR(16) NOT NULL CHECK (kind IN ('INVITE', 'APPLY', 'RECONFIRM')),
    -- 다시 묻기가 반복 일정의 한 회차에 대한 것일 때 그 회차의 원래 날짜. 계열 전체면 비어 있다.
    occurrence_date DATE,
    status          VARCHAR(16) NOT NULL CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED', 'CANCELED', 'EXPIRED')),
    created_at      TIMESTAMPTZ NOT NULL,
    decided_at      TIMESTAMPTZ,
    -- 답한 사람(본인·만든 사람). 정기 작업이 닫으면 비어 있다. FK를 두지 않는다 — 탈퇴해도 기록은 남는다.
    decided_by      UUID,
    -- 회차 날짜는 다시 묻기에만 있다.
    CONSTRAINT ck_team_schedule_requests_occurrence CHECK (kind = 'RECONFIRM' OR occurrence_date IS NULL),
    CONSTRAINT ck_team_schedule_requests_decided CHECK ((status = 'PENDING') = (decided_at IS NULL))
);

-- 요청·신청은 사람마다 한 줄 — 상태만 바뀐다(다시 신청하면 같은 줄을 PENDING으로).
CREATE UNIQUE INDEX uq_team_schedule_requests_invite_apply
    ON team_schedule_requests (schedule_id, user_id, kind)
    WHERE kind IN ('INVITE', 'APPLY');

-- 기다리는 다시 묻기는 (일정, 사람, 회차)마다 하나. 계열 전체(회차 없음)도 하나로 세려고 빈 날짜를 -infinity로 묶는다.
CREATE UNIQUE INDEX uq_team_schedule_requests_reconfirm_pending
    ON team_schedule_requests (schedule_id, user_id, COALESCE(occurrence_date, DATE '-infinity'))
    WHERE kind = 'RECONFIRM' AND status = 'PENDING';

-- 내가 답할 요청 모아 보기.
CREATE INDEX idx_team_schedule_requests_user_pending ON team_schedule_requests (user_id) WHERE status = 'PENDING';

-- 회차별 빠짐. 반복 일정의 한 회차만 시간이 바뀌어 다시 물었을 때 "못 가요"면 그 사람은 그 회차만 빠진다. 회차 예외
-- (schedule_occurrence_overrides)는 모두에게 같은 값이라 따로 둔다.
CREATE TABLE schedule_member_skips (
    schedule_id     UUID NOT NULL REFERENCES schedules (id) ON DELETE CASCADE,
    user_id         UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    occurrence_date DATE NOT NULL,
    PRIMARY KEY (schedule_id, user_id, occurrence_date)
);
