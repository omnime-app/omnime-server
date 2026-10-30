-- 빠진 줄의 까닭(사용자 10-30). 게시된 근무표에서 모임장이 뺀 사람(REMOVED)은 모임에 그대로라 이름을 보이고 "근무표에서 빠짐"을 달고, 모임을
-- 떠난 사람(TEAM_LEFT)만 이름 없는 "탈퇴한 멤버"로 남는다. left_at과 함께만 있다. 이미 빠진 줄은 모두 모임을 떠난 것이다(모임장이 빼면 줄을
-- 지우던 때라).
ALTER TABLE roster_members
    ADD COLUMN left_reason VARCHAR(16) CHECK (left_reason IN ('TEAM_LEFT', 'REMOVED'));
UPDATE roster_members SET left_reason = 'TEAM_LEFT' WHERE left_at IS NOT NULL;
ALTER TABLE roster_members
    ADD CONSTRAINT ck_roster_members_left_reason CHECK ((left_at IS NULL) = (left_reason IS NULL));
