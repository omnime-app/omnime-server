-- 모임 일정 시간 정하기(설계: 모임 일정 시간 정하기 서버 설계 2026-10-06). 일정을 만들기 전에 물어본 사람의 되는 시간을 모은다.
-- 모으는 동안에는 schedules에 아무것도 넣지 않는다 — 캘린더·겹침·목록 어디에도 걸리지 않는다. 표 다섯을 더한다.
--
-- 날짜·시각은 만든 사람의 시간대(timezone)로 읽는다. 이름·장소·메모는 사용자가 쓴 글이라 일정처럼 잠가 둔다(*_enc, AES-GCM).
-- 잠금은 투표 행 FOR UPDATE 하나다 — 마지막 답과 지금 마감이 같이 와도 이 행에서 줄을 선다. 전체 순서는 사용자 → 모임 → 투표 → 일정.
CREATE TABLE team_time_polls (
    id               UUID        PRIMARY KEY,
    -- 모임을 완전 삭제하면 투표도 함께 지워진다.
    team_id          UUID        NOT NULL REFERENCES teams (id) ON DELETE CASCADE,
    -- 만든 사람. 탈퇴 뒤 완전 삭제되면 투표도 함께 지워진다(사용자 행에 걸린 다른 표와 같다).
    created_by       UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    -- 일정 이름(정할 때 그대로). 길이(100자)는 앱 서버가 막는다 — 암호문이라 여기서 잴 수 없다.
    title_enc        BYTEA       NOT NULL,
    category_type    VARCHAR(16) NOT NULL CHECK (category_type IN ('PLAIN', 'ITINERARY')),
    audience         VARCHAR(16) NOT NULL CHECK (audience IN ('ALL', 'SELECTED')),
    apply_open       BOOLEAN     NOT NULL,
    -- 시간대(30분 칸) / 하루 종일(하루 칸).
    unit             VARCHAR(16) NOT NULL CHECK (unit IN ('TIME', 'DAY')),
    -- 날짜 선택(team_time_poll_dates) / 기간 선택(range_*).
    date_mode        VARCHAR(16) NOT NULL CHECK (date_mode IN ('DATES', 'RANGE')),
    range_start      DATE,
    range_end        DATE,
    -- 가능한 시간(TIME). 끝 00:00은 그날 자정(24:00)이다.
    window_start     TIME,
    window_end       TIME,
    -- 소요 시간(TIME, 30분 단위) / 소요 일수(DAY).
    duration_minutes INT,
    duration_days    INT,
    timezone         VARCHAR(64) NOT NULL,
    deadline_at      TIMESTAMPTZ NOT NULL,
    -- 정할 때 일정으로 옮기는 칸.
    location_enc     BYTEA,
    notes_enc        BYTEA,
    status           VARCHAR(16) NOT NULL CHECK (status IN ('OPEN', 'CLOSED', 'DECIDED', 'CANCELED', 'EXPIRED')),
    close_reason     VARCHAR(16) CHECK (close_reason IN ('ALL_ANSWERED', 'DEADLINE', 'EARLY')),
    closed_at        TIMESTAMPTZ,
    -- 정할 때 만든 일정. 그 일정을 지우면 투표 기록도 함께 지워진다(정함 CHECK가 빈 칸을 받지 않는다).
    schedule_id      UUID        REFERENCES schedules (id) ON DELETE CASCADE,
    decided_at       TIMESTAMPTZ,
    -- 다시 알리기(하루 한 번) · 마감 뒤 "정해 주세요" 알림(하루 한 번).
    reminded_at      TIMESTAMPTZ,
    nudged_at        TIMESTAMPTZ,
    created_at       TIMESTAMPTZ NOT NULL,
    updated_at       TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_team_time_polls_range CHECK (
        (date_mode = 'RANGE') = (range_start IS NOT NULL AND range_end IS NOT NULL)),
    CONSTRAINT ck_team_time_polls_range_order CHECK (range_end IS NULL OR range_start <= range_end),
    CONSTRAINT ck_team_time_polls_time CHECK (
        (unit = 'TIME') = (window_start IS NOT NULL AND window_end IS NOT NULL AND duration_minutes IS NOT NULL)),
    CONSTRAINT ck_team_time_polls_day CHECK ((unit = 'DAY') = (duration_days IS NOT NULL)),
    CONSTRAINT ck_team_time_polls_closed CHECK ((status = 'OPEN') = (closed_at IS NULL)),
    -- 마감 까닭은 마감한 투표에만 있다. 그만 모으기·닫힘(CANCELED·EXPIRED)은 OPEN에서 바로 올 수 있어 비어 있어도 된다.
    CONSTRAINT ck_team_time_polls_close_reason CHECK (status <> 'OPEN' OR close_reason IS NULL),
    CONSTRAINT ck_team_time_polls_decided CHECK (
        (status = 'DECIDED') = (schedule_id IS NOT NULL AND decided_at IS NOT NULL))
);

-- 모임 화면 "시간 모으는 중" 칸.
CREATE INDEX idx_team_time_polls_team ON team_time_polls (team_id) WHERE status IN ('OPEN', 'CLOSED');
-- 정기 작업이 마감할 투표를 찾는다.
CREATE INDEX idx_team_time_polls_due ON team_time_polls (deadline_at) WHERE status = 'OPEN';

-- 날짜 선택(DATES)으로 고른 날.
CREATE TABLE team_time_poll_dates (
    poll_id UUID NOT NULL REFERENCES team_time_polls (id) ON DELETE CASCADE,
    day     DATE NOT NULL,
    PRIMARY KEY (poll_id, day)
);

-- 정할 때 일정으로 옮기는 미리 알림. 일정의 미리 알림(schedule_reminders)과 같은 모양이다 — 음수는 시작 뒤다.
CREATE TABLE team_time_poll_reminders (
    poll_id        UUID NOT NULL REFERENCES team_time_polls (id) ON DELETE CASCADE,
    minutes_before INT  NOT NULL,
    PRIMARY KEY (poll_id, minutes_before)
);

-- 물어본 사람. 만든 사람도 든다. 답 상태를 여기 둔다 — 자동 마감 판단("PENDING이 0개")이 한 줄 질의로 끝난다.
CREATE TABLE team_time_poll_members (
    poll_id     UUID        NOT NULL REFERENCES team_time_polls (id) ON DELETE CASCADE,
    user_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    joined_via  VARCHAR(16) NOT NULL CHECK (joined_via IN ('CREATED', 'ASKED', 'APPLIED', 'JOINED_TEAM')),
    -- NONE = 되는 때가 없어요.
    answer      VARCHAR(16) NOT NULL CHECK (answer IN ('PENDING', 'AVAILABLE', 'NONE')),
    answered_at TIMESTAMPTZ,
    CONSTRAINT ck_team_time_poll_members_answered CHECK ((answer = 'PENDING') = (answered_at IS NULL)),
    PRIMARY KEY (poll_id, user_id)
);

-- 내가 고를 투표(확인할 요청).
CREATE INDEX idx_team_time_poll_members_user_pending ON team_time_poll_members (user_id) WHERE answer = 'PENDING';
-- 내가 물어본 사람인 투표(모임 화면 목록).
CREATE INDEX idx_team_time_poll_members_user ON team_time_poll_members (user_id);

-- 칠한 칸. TIME은 30분 칸의 시작 시각, DAY는 그날. 답을 고치면 그 사람 줄을 지우고 다시 넣는다. 물어본 사람 줄에 걸어 두어
-- 그 사람이 빠지면 칸도 함께 지워진다.
CREATE TABLE team_time_poll_cells (
    poll_id    UUID NOT NULL,
    user_id    UUID NOT NULL,
    slot_start TIMESTAMPTZ,
    day        DATE,
    CONSTRAINT fk_team_time_poll_cells_member FOREIGN KEY (poll_id, user_id)
        REFERENCES team_time_poll_members (poll_id, user_id) ON DELETE CASCADE,
    CONSTRAINT ck_team_time_poll_cells_one CHECK ((slot_start IS NULL) <> (day IS NULL))
);

-- 한 사람의 같은 칸은 하나. DATE → TIMESTAMPTZ 변환은 세션 시간대를 타서(IMMUTABLE이 아니라) 색인 식에 쓸 수 없어 둘로 나눈다.
CREATE UNIQUE INDEX uq_team_time_poll_cells_slot
    ON team_time_poll_cells (poll_id, user_id, slot_start) WHERE slot_start IS NOT NULL;
CREATE UNIQUE INDEX uq_team_time_poll_cells_day
    ON team_time_poll_cells (poll_id, user_id, day) WHERE day IS NOT NULL;
