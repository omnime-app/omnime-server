-- AI 대화에서 @으로 모임을 골라 요청한 새 일정 제안의 모임(2026-10-22). 받아들이면 그 모임 일정이 된다는 것은 team_id와 같지만,
-- 대화에서 나온 카드라 요청한 사람(user_id)만 본다 — team_id에 두면 모임의 "AI가 찾은 일정"에 올라 멤버 모두가 보고, 개인 조회(전부
-- team_id IS NULL)에서는 빠져 대화에서 사라진다. 그래서 칸을 따로 둔다. 둘 중 하나만 찬다.
-- 모임이 지워지면 그 모임 일정이 될 수 없으니 제안도 함께 지운다(team_id와 같다). 새 일정만이다.
ALTER TABLE interpretations
    ADD COLUMN asked_team_id UUID NULL REFERENCES teams (id) ON DELETE CASCADE,
    ADD CONSTRAINT ck_interpretations_asked_team CHECK (
        asked_team_id IS NULL OR (team_id IS NULL AND type = 'CREATE'));
