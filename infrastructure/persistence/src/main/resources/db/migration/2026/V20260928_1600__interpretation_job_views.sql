-- 달력에 물은 말("10월 6일 일정 뭐 있어?")의 답. 요청(잡) 하나에 하나다.
--
-- AI는 찾기 조건만 만들고 일정은 서버가 달력에서 찾는다. 남기는 것은 조건과 맞은 수, 앞의 다섯 줄(일정 id와 회차의 원래 날짜)뿐이다
-- — 제목·시각은 대화를 그릴 때 지금 값으로 읽는다. 답을 받은 뒤 옮긴 일정이 옛 시각으로 보이면 대화와 달력이 어긋난다.
--
-- from_date·to_date는 서버가 실제로 찾은 기간(사용자 시간대의 날짜, [from, to))이다. 앱의 "N개 더 보기"가 AI를 다시 부르지 않고
-- 같은 기간의 달력 목록을 연다.
--
-- query_enc는 사용자가 한 말("치과")이라 다른 사용자 글과 같은 봉투(SealedText)로 잠근다.
--
-- items는 [{"scheduleId":…,"occurrenceDate":"2026-10-06"|null}, …] JSON 배열이고 차례가 곧 번호(1부터)다. 줄의 일정이 지워져도 여기서
-- 지우지 않는다 — 그릴 때 그 줄만 빠지고 나머지 번호는 그대로다. 그래서 schedules를 참조하지 않는다. 원소로 질의할 일이 없어 별도
-- 테이블도 JSONB도 쓰지 않는다(object_keys와 같다).
CREATE TABLE interpretation_job_views (
    job_id      UUID PRIMARY KEY REFERENCES interpretation_jobs(id) ON DELETE CASCADE,
    from_date   DATE        NOT NULL,
    to_date     DATE        NOT NULL,
    -- 거른 성격의 이름을 쉼표로 이은 것. 거르지 않았으면 비어 있다.
    kinds       VARCHAR(64),
    query_enc   BYTEA,
    -- OPEN · DONE. 해냈는지로 거르지 않았으면 비어 있다.
    status      VARCHAR(8),
    next_match  BOOLEAN     NOT NULL,
    total       INTEGER     NOT NULL,
    items       TEXT        NOT NULL
);
