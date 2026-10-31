-- 개인 근무 일정에 넣을 때의 휴게 시간(분)을 복사해 둔다(개인 근무·연장 기획 2026-10-31 합계 절).
--
-- 왜: 앱이 "11월 · 근무 160시간 · 연장 12시간"을 낸다 — 근무 시간 = 일정 길이 − 휴게. 휴게를 시간대(category_shift_types)에서
--     그때그때 읽으면 시간대의 휴게를 고치는 순간 지난달 합계까지 바뀐다. 약칭·이름·색처럼(V20261031_2049) 넣을 때 값으로 복사한다.
--
-- shift_break_minutes  넣을 때의 휴게(분, 0 이상). 개인 근무(복사값이 있는 일정)에만 있다. 새로 넣는 근무에는 늘 있다.
-- 채우기: 이미 있는 개인 근무는 지금 그 시간대의 값으로 채운다(지운 일정 포함 — 되살리면 같은 합계). 시간대가 이미 지워져
--         id가 빈 근무는 값을 알 수 없어 비워 둔다 — 응답에서 빠지고 앱은 휴게 없이 센다.
ALTER TABLE schedules
    ADD COLUMN shift_break_minutes INT,
    ADD CONSTRAINT ck_schedules_shift_break_minutes
        CHECK (shift_break_minutes IS NULL OR (shift_break_minutes >= 0 AND shift_code IS NOT NULL));

UPDATE schedules s
SET shift_break_minutes = t.break_minutes
FROM category_shift_types t
WHERE s.shift_type_id = t.id;
