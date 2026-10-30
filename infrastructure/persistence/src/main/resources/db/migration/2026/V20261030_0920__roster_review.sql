-- 근무표 리뷰 고침(2026-10-30).
--
-- roster_assignments.forced  조건 무시하고 추가한 칸(화면 5절) — "조건 어김" 표시만 남고 그 어김은 경고·게시 확인 수에 그대로 든다.
--                            경고를 허용됨으로 바꾸는 것은 waived(이번만 허용, /assignments/waivers)뿐이다.
-- roster_members.left_at     모임을 떠난 때(화면 6절 "멤버가 모임을 나감"). 줄을 지우지 않고 "탈퇴한 멤버"로 남긴다 — 지난 칸은 남고
--                            앞으로 칸은 비운다. 다시 넣으면 비운다.
-- rosters.location_enc·notes_enc·reminder_minutes
--                            근무표의 장소·메모·미리 알림 — 게시하면 근무 일정에 실린다. 장소·메모는 사용자가 쓴 글이라 잠근다.
-- rosters.applied_reminder_minutes
--                            마지막 게시가 근무 일정에 적은 미리 알림. 근무표의 미리 알림이 이것과 달라졌을 때만 다음 게시가 앞으로 근무의
--                            미리 알림을 덮는다(멤버가 자기 근무에서 바꾼 알림을 지킨다). 게시 전에는 비어 있다.
ALTER TABLE roster_assignments
    ADD COLUMN forced BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE roster_members
    ADD COLUMN left_at TIMESTAMPTZ;

ALTER TABLE rosters
    ADD COLUMN location_enc             BYTEA,
    ADD COLUMN notes_enc                BYTEA,
    ADD COLUMN reminder_minutes         INT[] NOT NULL DEFAULT '{}',
    ADD COLUMN applied_reminder_minutes INT[];
