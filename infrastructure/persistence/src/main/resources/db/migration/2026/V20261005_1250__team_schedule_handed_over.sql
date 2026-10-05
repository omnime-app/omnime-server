-- 모임 일정의 주인이 넘어간 때(2026-10-05). 만든 사람이 모임을 떠나 다른 참여자가 주인이 되면 채운다 — 앱이 "만든 사람이 모임을
-- 나가서 ‘민지’ 님이 관리해요"를 그린다. 다시 넘어가면 그때로 바꾼다. 비어 있으면 만든 사람이 그대로 주인이다.
ALTER TABLE schedules
    ADD COLUMN team_handed_over_at TIMESTAMPTZ,
    -- 모임 일정이 아니면 넘어간 때도 없다(ck_schedules_team_fields와 같은 규칙). 지금 채워진 행이 없어 기존 행은 모두 통과한다.
    ADD CONSTRAINT ck_schedules_team_handed_over CHECK (team_id IS NOT NULL OR team_handed_over_at IS NULL);
