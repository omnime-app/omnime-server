-- 기념일이 세는 방식 둘. 서로의 칸을 쓰지 않는다.
--
-- "해마다"(생일·결혼기념일)는 매년 반복이고, anniversary_since_year가 있으면 "3주년"을 셀 수 있다.
-- 모르면 비워 둔다 — 그때는 D-수만 보인다. 없는 해를 지어내면 몇 번째인지가 틀린다.
--
-- "며칠째"(100일·1000일)는 반복이 아니다. 100·200·500·1000은 같은 간격이 아니라 어떤 반복 규칙으로도
-- 떨어지지 않는다. 그래서 규칙이 아니라 회차 목록이고, 날을 계산하는 일은 클라이언트가 한다.
--
-- 쉼표로 이은 문자열인 까닭은 recurrence_weekdays와 같다: 서버는 읽고 쓰기만 하고 조건으로 삼지 않는다.
ALTER TABLE schedules
    -- SMALLINT가 아니라 INTEGER다. 도메인이 Integer로 들고 있어 SMALLINT로 두면 Hibernate의
    -- 스키마 검증이 int2와 int4가 다르다고 거절한다. 해 하나를 두 바이트 아끼자고 타입을 가를 까닭이 없다.
    ADD COLUMN anniversary_since_year INTEGER
        CHECK (anniversary_since_year IS NULL OR anniversary_since_year BETWEEN 1900 AND 2999),
    ADD COLUMN milestone_days VARCHAR(128)
        CHECK (milestone_days IS NULL OR milestone_days ~ '^[1-9][0-9]{0,4}(,[1-9][0-9]{0,4})*$');
