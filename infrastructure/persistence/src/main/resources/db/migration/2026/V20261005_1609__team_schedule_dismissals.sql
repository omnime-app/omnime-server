-- 모임 일정 "관심 없음"(2026-10-05). 신청할 수 있는(CAN_APPLY) 모임 일정을 이 사람의 "참여할 수 있는 일정" 칸에서 빼 "관심
-- 없는 일정"으로 모은다. 사람마다의 표시라 자리(myPlace) 계산으로는 나오지 않아 표로 둔다 — 자리는 그대로 CAN_APPLY다.
-- 참여를 신청하거나 모임을 떠나면 지우고, 일정 시간이 바뀌어도 그대로 둔다. 일정·사람이 지워지면 함께 지워진다.
CREATE TABLE team_schedule_dismissals (
    schedule_id  UUID        NOT NULL REFERENCES schedules (id) ON DELETE CASCADE,
    user_id      UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    dismissed_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (schedule_id, user_id)
);

-- 모임을 떠날 때 그 사람의 줄을 지운다 — 기본 키는 일정이 앞이라 사람으로 찾을 색인을 따로 둔다.
CREATE INDEX idx_team_schedule_dismissals_user ON team_schedule_dismissals (user_id);
