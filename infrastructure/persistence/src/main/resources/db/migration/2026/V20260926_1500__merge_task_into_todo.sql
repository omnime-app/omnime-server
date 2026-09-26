-- 성격 작업(TASK)을 할 일(TODO)에 합친다(2026-09-26 사용자 결정). 할 일에서 하위 작업을 추가·체크한다.
--
-- 하위 작업·체크 기록은 일정에 붙어 있어 손대지 않는다 — 작업이던 카테고리가 할 일이 되어도 그 일정의 하위 작업은
-- 그대로다. 옛 앱(1.8.0 이하)은 작업일 때만 하위 작업 칸을 그려, 할 일이 된 일정의 하위 작업이 1.9.0으로 올릴 때까지
-- 보이지 않는다(데이터는 남는다).
UPDATE schedule_categories SET type = 'TODO' WHERE type = 'TASK';

-- 서버는 옛 앱이 보내는 TASK를 받아 TODO로 읽는다. 표에는 다시 들어오지 못하게 막는다.
ALTER TABLE schedule_categories DROP CONSTRAINT schedule_categories_type_check;
ALTER TABLE schedule_categories
    ADD CONSTRAINT schedule_categories_type_check CHECK (type IN ('PLAIN', 'TODO', 'CHALLENGE', 'ANNIVERSARY'));
