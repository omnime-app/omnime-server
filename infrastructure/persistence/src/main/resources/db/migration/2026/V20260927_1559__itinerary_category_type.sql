-- 종류의 성격에 여정(ITINERARY)을 더한다. 여정 일정은 날짜로만 잡고(하루 종일, 반복 없음) 시각은 코스가 가진다.
-- 있는 값은 건드리지 않는다 — 제약만 넓힌다.
ALTER TABLE schedule_categories DROP CONSTRAINT schedule_categories_type_check;
ALTER TABLE schedule_categories
    ADD CONSTRAINT schedule_categories_type_check
    CHECK (type IN ('PLAIN', 'TODO', 'CHALLENGE', 'ANNIVERSARY', 'ITINERARY'));
