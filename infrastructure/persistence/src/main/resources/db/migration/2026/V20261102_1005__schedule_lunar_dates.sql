-- 음력 일정(2026-11-02, 기획 lunar-schedule-server-design). 사용자가 음력으로 고른 일정에 음력 곁 줄 하나를 둔다 — 일정 하나에 0~1줄,
-- 줄이 있으면 음력 일정이다. 11-01 재설계 원칙("모든 일정은 schedules에서 시작, 종류별은 곁 표")을 따른다.
--
-- schedules.start_at은 첫 회차의 실제 양력 시각 그대로다. 해는 적지 않는다(시작 시각을 일정 시간대로 읽은 날의 음력 해다). 매월·매년 반복이면
-- 회차 엔진(ScheduleOccurrences)이 이 줄과 음력 달 자료 파일(domain:schedule resources/lunar/<달력>.json)로 음력을 따라 돈다 — 반복 값은
-- 그대로 MONTHLY·YEARLY다(새 반복 값을 만들면 옛 앱이 "반복 없음"으로 읽는다).
--
-- calendar: 어느 나라 음력인가. 지금은 한국 음력(KOREAN)만 — 나라를 더할 때 허용 값과 자료 파일만 넓힌다(설계 9절).
-- lunar_month·lunar_day·leap: 사용자가 고른 음력 달·날·윤달. 그해에 윤달이 없거나 30일이 없으면 엔진이 평달·그 달 마지막 날로 옮긴다.
--
-- 일정은 지움 표시라 줄은 그대로 남고 되살리면 같은 id로 돌아온다. 진짜 삭제(탈퇴 정리)는 외래 키가 함께 지운다.
CREATE TABLE schedule_lunar_dates (
    schedule_id UUID PRIMARY KEY REFERENCES schedules (id) ON DELETE CASCADE,
    calendar    TEXT NOT NULL CONSTRAINT ck_schedule_lunar_dates_calendar CHECK (calendar IN ('KOREAN')),
    lunar_month SMALLINT NOT NULL CONSTRAINT ck_schedule_lunar_dates_month CHECK (lunar_month BETWEEN 1 AND 12),
    lunar_day   SMALLINT NOT NULL CONSTRAINT ck_schedule_lunar_dates_day CHECK (lunar_day BETWEEN 1 AND 30),
    leap        BOOLEAN NOT NULL
);
