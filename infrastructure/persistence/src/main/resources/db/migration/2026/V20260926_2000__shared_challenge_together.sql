-- 함께하는 챌린지. 공유된 챌린지는 사람마다 체크하고, 그 회차에 셀 사람이 모두 체크하면 완료다(2026-09-26 결정).
-- 완료는 지금처럼 schedule_completions가 진실이다 — 연속·완료 수·위젯이 그대로 그것을 읽는다. 여기 두 표는
-- 완료를 정하는 재료다.

-- 사람마다의 체크. 회차의 키는 schedule_completions와 같은 원래 날짜다. 공유한 사람의 체크도 여기 적는다.
CREATE TABLE schedule_member_checks (
    schedule_id UUID        NOT NULL REFERENCES schedules(id) ON DELETE CASCADE,
    occurred_on DATE        NOT NULL,
    user_id     UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    checked_at  TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (schedule_id, occurred_on, user_id)
);

-- 함께하는 사람이 체크할 수 있던 기간(체크만 가능·편집 가능). 들어오거나 권한이 체크 이상으로 바뀌면 열고, 나가거나
-- 빠지거나 보기만 가능으로 바뀌면 닫는다. 멤버 행은 나가면 지워지지만 이 행은 남는다 — 지난 회차를 그때의 사람으로
-- 다시 세는 재료다("그날그날 기록"). 공유한 사람은 적지 않는다 — 늘 센다.
CREATE TABLE schedule_member_periods (
    schedule_id UUID        NOT NULL REFERENCES schedules(id) ON DELETE CASCADE,
    user_id     UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    started_at  TIMESTAMPTZ NOT NULL,
    ended_at    TIMESTAMPTZ,
    PRIMARY KEY (schedule_id, user_id, started_at)
);

-- 한 사람에게 열린 기간은 하나뿐이다.
CREATE UNIQUE INDEX uq_schedule_member_periods_open ON schedule_member_periods (schedule_id, user_id)
    WHERE ended_at IS NULL;

-- 지금 체크할 수 있는 멤버는 들어온 때부터 센다.
INSERT INTO schedule_member_periods (schedule_id, user_id, started_at)
SELECT schedule_id, user_id, joined_at FROM schedule_members WHERE role IN ('EDITOR', 'CHECKER');

-- 이미 완료된 공유 챌린지 회차는 그때의 모두가 체크한 것으로 옮겨 적는다 — 적지 않으면 오늘 회차에 누가 한 번 더 누르는 순간
-- "1/3"으로 다시 셈해 완료가 풀린다. 공유한 사람과 지금 체크할 수 있는 멤버다.
INSERT INTO schedule_member_checks (schedule_id, occurred_on, user_id, checked_at)
SELECT c.schedule_id, c.occurred_on, s.user_id, c.completed_at
  FROM schedule_completions c
  JOIN schedules s ON s.id = c.schedule_id
  JOIN schedule_categories cat ON cat.id = s.category_id AND cat.type = 'CHALLENGE'
 WHERE EXISTS (SELECT 1 FROM schedule_members m WHERE m.schedule_id = c.schedule_id AND m.role IN ('EDITOR', 'CHECKER'))
ON CONFLICT DO NOTHING;
INSERT INTO schedule_member_checks (schedule_id, occurred_on, user_id, checked_at)
SELECT c.schedule_id, c.occurred_on, m.user_id, c.completed_at
  FROM schedule_completions c
  JOIN schedule_members m ON m.schedule_id = c.schedule_id
  JOIN schedules s ON s.id = c.schedule_id
  JOIN schedule_categories cat ON cat.id = s.category_id AND cat.type = 'CHALLENGE'
 WHERE m.role IN ('EDITOR', 'CHECKER')
ON CONFLICT DO NOTHING;

-- 알림 갈래 "함께하는 챌린지". 새 갈래라 켜진 채로 시작한다.
ALTER TABLE notification_settings ADD COLUMN shared_challenge_enabled BOOLEAN NOT NULL DEFAULT TRUE;
