-- 일정 공유. 일정은 복사하지 않는다 — 소유자는 지금처럼 schedules.user_id이고, 함께하는 사람(편집 가능·보기만 가능)을
-- 여기 둔다. 소유자까지 이 표로 옮기지 않는 이유는 일정 읽기 질의 수십 개가 s.user_id로 걸려 있고, 소유자는 늘 한 명이라
-- 컬럼 하나로 충분하기 때문이다(설계: 일정 공유 서버 설계 2026-09-25).
--
-- 초대 링크(schedule_share_links)는 다음 마이그레이션에서 더한다. 이 표만으로는 멤버가 생기지 않는다.
CREATE TABLE schedule_members (
    schedule_id UUID NOT NULL REFERENCES schedules(id) ON DELETE CASCADE,
    user_id     UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role        VARCHAR(16) NOT NULL CHECK (role IN ('EDITOR', 'VIEWER')),
    -- 이 사람의 카테고리. 카테고리는 사람마다 자기 것이라 소유자의 것을 보여 줄 수 없다. 처음에는 비어 있다(카테고리 없음).
    category_id UUID REFERENCES schedule_categories(id) ON DELETE SET NULL,
    -- 어느 링크로 들어왔는지. 링크를 지워도 멤버는 남으므로 외래 키를 걸지 않는다.
    joined_via  UUID,
    joined_at   TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (schedule_id, user_id)
);

-- 내가 함께하는 일정 찾기. 달력·검색이 이 사람 기준으로 읽는다.
CREATE INDEX idx_schedule_members_user ON schedule_members (user_id, schedule_id);

-- 이 사람의 알림. 소유자의 알림은 schedule_reminders 그대로다.
CREATE TABLE schedule_member_reminders (
    schedule_id    UUID NOT NULL,
    user_id        UUID NOT NULL,
    minutes_before INT  NOT NULL,
    PRIMARY KEY (schedule_id, user_id, minutes_before),
    FOREIGN KEY (schedule_id, user_id) REFERENCES schedule_members (schedule_id, user_id) ON DELETE CASCADE
);

-- 마지막 수정. updated_at은 소유자의 카테고리·알림처럼 함께 보지 않는 값에도 움직이므로 따로 둔다.
-- 둘 다 비어 있으면 만든 뒤 함께 보는 값이 바뀐 적 없다는 뜻이다. updated_by에 외래 키를 걸지 않는다 — 탈퇴해도 기록은 남는다.
ALTER TABLE schedules
    ADD COLUMN updated_by         UUID,
    ADD COLUMN content_updated_at TIMESTAMPTZ;
