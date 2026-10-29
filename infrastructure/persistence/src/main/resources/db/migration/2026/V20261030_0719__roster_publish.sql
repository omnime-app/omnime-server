-- 근무표 게시(설계: 근무표 서버 설계 2026-10-30, PR 2 "게시"). 배정 한 칸 = 그 멤버 한 사람만의 모임 일정 하나(4절 A).
--
-- rosters.timezone       근무 시각(벽시계)을 일정의 순간으로 바꾸는 시간대. 처음 게시할 때 앱이 보낸 값으로 정하고 바꾸지 않는다 —
--                        서버는 시간대를 추론하지 않는다(일정 규칙). 게시 전에는 비어 있다.
-- roster_members.first_published_revision
--                        이 멤버가 처음 든 게시 revision. 다시 게시할 때 "새로 들어온 멤버"(올라왔어요 알림)를 가른다.
-- roster_assignments.schedule_id
--                        게시된 칸이 만든 모임 일정. 다듬기 revision의 칸은 비어 있다. 일정 행은 지움 표시만 하므로 실제로 비워지는
--                        것은 탈퇴 정리(진짜 삭제)뿐이다.
-- schedules.roster_id    거꾸로 가는 표시 — 이 일정은 근무표가 만든 근무다. 모임 일정 목록·모임 상세에서 빼고, 근무는 근무표에서만
--                        바뀌게(앱의 고치기·지우기·참여 요청을 막는다) 서버가 이것을 본다. 외래 키를 두지 않는다 — 모임을 완전히
--                        지우면 한 문장 안에서 근무표가 지워지며(모임 → 근무표 CASCADE) 같은 일정 행을 team_id SET NULL이 다시
--                        고치는데, 그때 이 칸의 외래 키가 이미 없는 근무표를 가리켜 모임 지우기가 실패한다. 그때 일정은 이미 지움
--                        표시(TEAM_DELETED)이고 분석은 이 id로 근무표를 잇는다(deleted_team_id와 같은 까닭).
-- schedules.deleted_via  ROSTER — 근무표가 지웠다(다시 게시해 빠진 칸, 근무표 지우기). 되살리지 않는다.
ALTER TABLE rosters
    ADD COLUMN timezone VARCHAR(64);

ALTER TABLE roster_members
    ADD COLUMN first_published_revision INT CHECK (first_published_revision >= 1);

ALTER TABLE roster_assignments
    ADD COLUMN schedule_id UUID REFERENCES schedules (id) ON DELETE SET NULL;

-- 일정 응답의 근무 표시(shift)가 일정 id로 칸을 찾는다.
CREATE INDEX idx_roster_assignments_schedule ON roster_assignments (schedule_id) WHERE schedule_id IS NOT NULL;

ALTER TABLE schedules
    ADD COLUMN roster_id UUID,
    ADD CONSTRAINT ck_schedules_roster_team CHECK (roster_id IS NULL OR team_id IS NOT NULL OR deleted_at IS NOT NULL),
    DROP CONSTRAINT ck_schedules_deleted_via,
    ADD CONSTRAINT ck_schedules_deleted_via
        CHECK (deleted_via IS NULL OR deleted_via IN ('APP', 'PROPOSAL', 'SYNC', 'TEAM', 'TEAM_DELETED', 'ROSTER'));

-- 근무표 지우기가 이어진 일정을 찾는다.
CREATE INDEX idx_schedules_roster ON schedules (roster_id) WHERE roster_id IS NOT NULL;
