-- AI 제안이 반복 일정을 담을 자리. 확정 일정(schedules)에는 recurrence_rule / recurrence_end_at이 이미
-- 있는데 그 사이의 제안 테이블에만 없어서, 모델이 "매주 화요일"을 읽어내도 수락하는 순간 사라졌다.
--
-- recurrence는 RRULE 문자열이 아니라 ScheduleRecurrence 열거형(NONE|DAILY|WEEKLY|MONTHLY|YEARLY)이다.
-- schedules.recurrence_rule과 같은 표현이어야 수락 시점에 그대로 옮길 수 있다.
--
-- 기본값을 'NONE'으로 두어 이미 쌓인 제안은 반복 없음이 된다 — 예전 지시문은 반복을 묻지도 않았다.
ALTER TABLE interpretations
    ADD COLUMN proposed_recurrence        VARCHAR(32) NOT NULL DEFAULT 'NONE',
    ADD COLUMN proposed_recurrence_end_at TIMESTAMPTZ;
