-- 음력 제안(2026-11-02, 기획 lunar-schedule-server-design 7절). Omni가 사람이 음력으로 말한 일정("엄마 생신 음력 9월 20일")을 진짜 음력 일정으로
-- 제안한다 — 제안이 음력 날을 들고 있다가 수락하면 일정의 음력 곁 줄(schedule_lunar_dates)이 된다. 새 표 없이 제안 표(interpretations)에 칸만 더한다.
--
-- 모양은 schedule_lunar_dates와 같다(달력·달·날·윤달, 해는 시작 시각의 날이 그 해다). 넷이 함께 차거나 함께 빈다 — 비면 양력 제안이다.
-- 생성 제안은 만들 일정의 음력 날이고, 변경 제안은 "이 음력 날로 옮겨 음력 일정으로"다(proposed_date가 그 날의 양력).
ALTER TABLE interpretations
    ADD COLUMN proposed_lunar_calendar TEXT
        CONSTRAINT ck_interpretations_lunar_calendar CHECK (proposed_lunar_calendar IN ('KOREAN')),
    ADD COLUMN proposed_lunar_month SMALLINT
        CONSTRAINT ck_interpretations_lunar_month CHECK (proposed_lunar_month BETWEEN 1 AND 12),
    ADD COLUMN proposed_lunar_day SMALLINT
        CONSTRAINT ck_interpretations_lunar_day CHECK (proposed_lunar_day BETWEEN 1 AND 30),
    ADD COLUMN proposed_lunar_leap BOOLEAN,
    ADD CONSTRAINT ck_interpretations_lunar_whole CHECK (
        (proposed_lunar_calendar IS NULL AND proposed_lunar_month IS NULL AND proposed_lunar_day IS NULL
            AND proposed_lunar_leap IS NULL)
        OR (proposed_lunar_calendar IS NOT NULL AND proposed_lunar_month IS NOT NULL AND proposed_lunar_day IS NOT NULL
            AND proposed_lunar_leap IS NOT NULL));
