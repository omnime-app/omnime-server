-- 모임 일정의 성격(2026-10-04 결정). 모임 일정은 개인 종류(category_id)도 색(color)도 없지만 성격은 있다 — 일정·할 일·챌린지·
-- 기념일·여정. 그 일정의 동작(체크·함께하는 챌린지·D-day·코스)은 성격이 정한다. 개인 일정은 주인 종류의 성격을, 모임 일정은 이 칸을
-- 쓴다. 값은 schedule_categories.type과 같다.
ALTER TABLE schedules
    ADD COLUMN team_category_type VARCHAR(16)
        CHECK (team_category_type IN ('PLAIN', 'TODO', 'CHALLENGE', 'ANNIVERSARY', 'ITINERARY')),
    -- 모임 일정이면 성격이 있고, 아니면 없다. 지금 모임 일정은 하나도 없어(만들기 API가 이번에 들어온다) 기존 행은 모두 통과한다.
    ADD CONSTRAINT ck_schedules_team_category_type CHECK ((team_id IS NULL) = (team_category_type IS NULL));
