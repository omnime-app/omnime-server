-- 근무표 신청 받기(설계: 근무표 서버 설계 2026-10-30, PR 3 "신청 받기"). 멤버 신청·다시 알리기·물어보기 표를 더하고, 근무표에 마감 하루 전
-- 알림을 보냈다는 표시를 더한다.
--
-- rosters.requests_due_notified_at
--                        "신청이 내일 마감돼요"를 보낸 때. 정기 작업이 이 칸이 빈 근무표만 고른다 — 같은 알림을 두 번 보내지 않게 하는
--                        상태다(알림 열쇠가 한 번 더 막는다).
-- roster_requests        한 사람의 신청 묶음 — 원하는 근무 수·하고 싶은 말(사용자가 쓴 글이라 잠근다)·보낸 시각. 보낼 때마다 통째로 바뀐다.
-- roster_request_days    신청 한 날(안 돼요·휴무 희망·원해요). 지우지 않는다 — 다시 보내면 앞의 날들에 지움 표시(deleted_at)가 남고,
--                        물어보기를 수락해 빠지는 "안 돼요"도 지움 표시다(사용자 데이터 지움 표시 원칙). 지금 날은 한 날에 하나다.
-- roster_request_reminders
--                        모임장의 "아직 안 한 멤버에게 다시 알리기" — 한 사람에게 하루(근무표 시간대의 날) 한 줄. 줄이 있으면 그날은 다시
--                        보내지 않는다.
-- roster_asks            물어보기 — 모임장이 한 사람에게 칸 하나를 맡아 줄 수 있는지 묻는다. 대기에서 한 번만 답한다. 한 칸(사람·날·근무)에
--                        대기 중인 것은 하나다. 답한 것도 남긴다.
--
-- 사용자 행이 탈퇴 정리로 지워지면 그 사람의 줄은 함께 지워진다(사용자 행에 걸린 다른 근무표 표와 같다).
ALTER TABLE rosters
    ADD COLUMN requests_due_notified_at TIMESTAMPTZ;

-- 정기 작업이 받는 중인 근무표를 마감 시각으로 고른다.
CREATE INDEX idx_rosters_requesting ON rosters (request_deadline) WHERE status = 'REQUESTING' AND deleted_at IS NULL;

CREATE TABLE roster_requests (
    roster_id           UUID        NOT NULL REFERENCES rosters (id) ON DELETE CASCADE,
    user_id             UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    -- 이 기간 원하는 근무 수(되도록). 상한(기간 일수)은 앱 서버가 막는다.
    desired_shift_count SMALLINT    CHECK (desired_shift_count >= 0),
    -- 하고 싶은 말. 길이(200자)는 앱 서버가 막는다 — 암호문이라 여기서 잴 수 없다.
    note_enc            BYTEA,
    submitted_at        TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (roster_id, user_id)
);

CREATE TABLE roster_request_days (
    id         UUID        PRIMARY KEY,
    roster_id  UUID        NOT NULL,
    user_id    UUID        NOT NULL,
    work_date  DATE        NOT NULL,
    kind       VARCHAR(16) NOT NULL CHECK (kind IN ('UNAVAILABLE', 'OFF_WISH', 'SHIFT_WISH')),
    -- 원해요의 근무 시간대 — 근무 규칙 덩어리 안의 id. 다른 표시면 비어 있다.
    shift_id   VARCHAR(40),
    created_at TIMESTAMPTZ NOT NULL,
    deleted_at TIMESTAMPTZ,
    CONSTRAINT fk_roster_request_days_request FOREIGN KEY (roster_id, user_id)
        REFERENCES roster_requests (roster_id, user_id) ON DELETE CASCADE,
    CONSTRAINT ck_roster_request_days_shift CHECK ((kind = 'SHIFT_WISH') = (shift_id IS NOT NULL))
);

-- 지금 신청은 한 날에 하나.
CREATE UNIQUE INDEX uq_roster_request_days_date
    ON roster_request_days (roster_id, user_id, work_date) WHERE deleted_at IS NULL;

CREATE TABLE roster_request_reminders (
    roster_id   UUID        NOT NULL REFERENCES rosters (id) ON DELETE CASCADE,
    user_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    remind_date DATE        NOT NULL,
    reminded_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (roster_id, user_id, remind_date)
);

CREATE TABLE roster_asks (
    id           UUID        PRIMARY KEY,
    roster_id    UUID        NOT NULL REFERENCES rosters (id) ON DELETE CASCADE,
    user_id      UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    work_date    DATE        NOT NULL,
    shift_id     VARCHAR(40) NOT NULL,
    -- 포지션 없는 근무 규칙이면 비어 있다.
    position_id  VARCHAR(40),
    status       VARCHAR(16) NOT NULL CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED', 'CANCELLED')),
    -- 물어본 모임장. FK를 두지 않는다 — 탈퇴해도 물어본 기록은 남는다.
    asked_by     UUID        NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL,
    responded_at TIMESTAMPTZ
);

-- 한 칸에 대기 중인 물어보기는 하나.
CREATE UNIQUE INDEX uq_roster_asks_pending
    ON roster_asks (roster_id, user_id, work_date, shift_id) WHERE status = 'PENDING';
-- 근무표의 물어보기 목록.
CREATE INDEX idx_roster_asks_roster ON roster_asks (roster_id, created_at);
