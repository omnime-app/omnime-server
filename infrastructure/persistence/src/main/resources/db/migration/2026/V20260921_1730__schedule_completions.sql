-- 일정의 회차별 완료 기록.
--
-- 일정 행에 completed 한 칸을 두면 안 된다. 반복은 규칙 하나로 저장하고 회차로 펼치지 않으므로,
-- 매일 반복하는 일정에 칸 하나를 두면 오늘 체크한 순간 지난 회차와 앞으로의 회차가 모두 완료로 보인다.
--
-- 반복하지 않는 일정도 같은 표를 쓴다 — 회차가 하나뿐인 것으로 본다. 표를 둘로 나누면 "완료"를 읽는
-- 길이 둘이 되고, 그 둘은 언젠가 어긋난다.
--
-- occurred_on이 DATE인 것은 체크가 "그날 했나"이지 "몇 시에 했나"가 아니기 때문이다. 어느 날인지는
-- 그 일정의 시간대로 정한다 — 사용자가 시간대를 바꿔도 이미 체크한 날이 옆으로 밀리면 안 된다.
--
-- completed_at은 지금 읽는 곳이 없지만 남긴다. "언제 체크했나"는 되돌릴 때와 통계에 쓰이고, 없애 놓고
-- 나중에 만들면 그 사이 기록은 영영 없다.
CREATE TABLE schedule_completions (
    schedule_id  UUID        NOT NULL REFERENCES schedules(id) ON DELETE CASCADE,
    occurred_on  DATE        NOT NULL,
    completed_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (schedule_id, occurred_on)
);

-- 달력 한 화면은 여러 일정의 구간 기록을 한 번에 읽는다.
CREATE INDEX idx_schedule_completions_occurred_on ON schedule_completions (occurred_on);
