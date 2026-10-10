-- 모임 일정의 "참여자도 수정할 수 있어요"(2026-10-09 결정). 거짓이면 참여자는 체크만 한다 — 완료·하위 작업 체크와 자기 알림은 되고
-- 내용(제목·시간·장소·메모·반복·코스·하위 작업 목록)은 만든 사람만 고친다. 멤버 줄(schedule_members.role)은 편집 그대로 두고 권한
-- 판단이 이 칸으로 깎는다 — 설정을 바꿀 때 멤버 줄을 고쳐 쓰지 않는다. 새 모임 일정의 기본은 거짓이고 앱이 만들 때 고른다.
ALTER TABLE schedules
    ADD COLUMN team_participants_can_edit BOOLEAN;

-- 이미 있는 모임 일정은 참 — 지금까지처럼 참여자가 편집자다. 바꾸지 않으면 배포하는 순간 참여자의 고치기가 막힌다.
UPDATE schedules SET team_participants_can_edit = TRUE WHERE team_id IS NOT NULL;

-- 모임 일정이면 정해져 있고, 아니면 없다(ck_schedules_team_category_type과 같은 규칙).
ALTER TABLE schedules
    ADD CONSTRAINT ck_schedules_team_participants_can_edit
        CHECK ((team_id IS NULL) = (team_participants_can_edit IS NULL));
