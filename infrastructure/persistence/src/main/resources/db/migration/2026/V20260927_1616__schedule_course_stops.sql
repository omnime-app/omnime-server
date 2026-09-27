-- 여정의 코스. 코스 한 줄 = 날 + 시각(없으면 "시간 미정") + 들를 곳(+ 장소·메모).
--
-- 하위 작업(schedule_steps)을 넓히지 않고 따로 둔다 — 하위 작업은 "날이 없다"를 전제로 짜여 있다(회차별 체크, 성격 바꿀 때
-- 메모로 옮기기). 차례 번호는 두지 않는다: 차례는 날 → 시각 → 적은 때가 정하고, 함께 고치는 사람끼리 번호가 겹치지 않는다.
-- 글 세 칸은 다른 일정 글처럼 잠가 둔다(SealedText). 평문 칸은 없다.
CREATE TABLE schedule_course_stops (
    id           UUID        PRIMARY KEY,
    schedule_id  UUID        NOT NULL REFERENCES schedules (id) ON DELETE CASCADE,
    day          DATE        NOT NULL,
    at_time      TIME,
    title_enc    BYTEA       NOT NULL,
    location_enc BYTEA,
    memo_enc     BYTEA,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_schedule_course_stops_schedule_day ON schedule_course_stops (schedule_id, day, at_time);
