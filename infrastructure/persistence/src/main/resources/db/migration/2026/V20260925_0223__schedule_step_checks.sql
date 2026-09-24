-- 반복 일정의 하위 작업 체크를 회차 날짜별로 둔다.
--
-- 지금은 계열 전체가 한 목록·한 체크(schedule_steps.done_at)를 같이 써서, 한 회차를 완료하면 모든 회차의 단계가
-- 체크된다. 목록(제목·순서)은 계열이 함께 쓰고, 체크만 (단계, 회차의 원래 날짜)로 나눈다. 반복하지 않는 일정은 지금
-- 칸(done_at) 그대로다 — 날짜를 바꿔도 체크가 따라가야 하는데 날짜 키로 두면 옛 날짜에 남는다.
--
-- step_id에 외래 키를 걸지 않는다. 단계 목록 저장이 "전부 지우고 다시 넣기"라 ON DELETE CASCADE면 저장할 때마다
-- 체크가 전부 사라진다. 저장이 줄 id를 제목으로 물려받고, 같은 트랜잭션에서 사라진 줄의 체크만 지운다.
CREATE TABLE schedule_step_checks (
    schedule_id     UUID        NOT NULL REFERENCES schedules(id) ON DELETE CASCADE,
    -- schedule_steps.id. 외래 키 없음(위).
    step_id         UUID        NOT NULL,
    -- 회차의 원래 날짜(회차 예외·완료 기록과 같은 키).
    occurrence_date DATE        NOT NULL,
    done_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (step_id, occurrence_date)
);

CREATE INDEX idx_schedule_step_checks_schedule_date ON schedule_step_checks (schedule_id, occurrence_date);

-- 되채움: 반복 일정의 계열 공유 체크를 "체크한 날(일정 시간대)"의 회차로 옮기고 계열 칸은 비운다.
-- 손실이 있다 — 체크한 날이 회차가 아닌 날이면 그 체크는 어떤 회차에도 보이지 않는다. 지금 동작 자체가 버그(모든
-- 회차에 보임)라 "그날 한 것"으로 두는 것이 가장 설명하기 쉽다. 운영 적용 전에 옮길 건수를 조회문으로 세어 둔다.
INSERT INTO schedule_step_checks (schedule_id, step_id, occurrence_date, done_at)
SELECT st.schedule_id, st.id, (st.done_at AT TIME ZONE s.timezone)::date, st.done_at
  FROM schedule_steps st JOIN schedules s ON s.id = st.schedule_id
 WHERE st.done_at IS NOT NULL AND s.recurrence_rule IS NOT NULL AND s.recurrence_rule <> 'NONE';

UPDATE schedule_steps st SET done_at = NULL
  FROM schedules s
 WHERE s.id = st.schedule_id AND st.done_at IS NOT NULL
   AND s.recurrence_rule IS NOT NULL AND s.recurrence_rule <> 'NONE';
