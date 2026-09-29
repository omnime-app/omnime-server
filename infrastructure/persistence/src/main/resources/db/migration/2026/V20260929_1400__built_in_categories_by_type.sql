-- 가입 시드가 성격마다 하나(SCHEDULE·TODO·CHALLENGE·ANNIVERSARY·TRIP)로 바뀌었다. 전에 심은 넷(MEETING·DEADLINE·TASK·PERSONAL)의
-- 표시를 비운다 — 이 칸은 시드가 같은 것을 두 번 만들지 않게 하는 표시일 뿐이고, 그 값을 읽는 enum이 이제 없다.
--
-- 이미 가입한 사람의 종류는 이름·색·성격·순서 그대로다. 달라지는 것은 목록 응답의 builtIn이 false가 되는 것뿐이고,
-- 앱은 그 값으로 동작을 가르지 않는다(한도는 가진 전부를 센다).
UPDATE schedule_categories
SET built_in_key = NULL
WHERE built_in_key IN ('MEETING', 'DEADLINE', 'TASK', 'PERSONAL');
