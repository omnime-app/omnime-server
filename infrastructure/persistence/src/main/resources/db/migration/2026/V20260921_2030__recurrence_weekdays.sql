-- 매주 반복이 어느 요일에 도는지. 1=월 … 7=일 (ISO-8601).
--
-- enum(ScheduleRecurrence)을 늘리지 않고 칸을 더한다. WEEKLY_MON_WED 같은 값을 만들면 조합이
-- 127가지가 되고 기존 WEEKLY를 읽는 곳이 전부 깨진다.
--
-- 비어 있으면 시작일의 요일로 읽는다 — 지금까지의 동작이 그것이고, 비어 있는 것이 곧 그 뜻이다.
-- 값을 지어내 채우면 사용자가 고른 적 없는 요일이 저장된다.
--
-- 배열이 아니라 쉼표로 이은 문자열인 까닭: 서버는 이 값을 읽고 쓰기만 하고 조건으로 삼지 않는다.
-- 회차로 펼치는 일은 클라이언트가 하므로 SQL에서 요일을 걸러 볼 일이 없고, 일곱 자리 남짓한 값에
-- 배열 타입 매핑을 들이는 비용이 더 크다.
ALTER TABLE schedules
    ADD COLUMN recurrence_weekdays VARCHAR(16)
        CHECK (recurrence_weekdays IS NULL OR recurrence_weekdays ~ '^[1-7](,[1-7])*$');
