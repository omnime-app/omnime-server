-- 할 일 하나를 이루는 단계.
--
-- schedules에 parent_schedule_id를 두지 않는다. 단계에는 날짜가 없는데 schedules의 조회는 전부 날짜로
-- 거른다 — 날짜 없는 행이 섞이면 목록·기간·검색·동기화·내보내기에 모두 "단계는 빼고"가 붙어야 하고,
-- 한 군데만 빠뜨리면 달력에 단계가 일정으로 뜬다.
--
-- (schedule_id, sort_order) 유니크는 순서가 겹치지 않게 한다. 순서를 바꾸는 화면은 목록을 통째로
-- 다시 쓰므로 중간 상태가 남지 않는다.
--
-- done_at이 NULL이면 아직 안 한 것이다. 불리언 대신 시각을 두는 것은 "언제 했나"가 나중에 쓰이기
-- 때문이다 — 일정의 완료 기록(schedule_completions.completed_at)과 같은 까닭이다.
CREATE TABLE schedule_steps (
    id          UUID PRIMARY KEY,
    schedule_id UUID         NOT NULL REFERENCES schedules(id) ON DELETE CASCADE,
    title       VARCHAR(255) NOT NULL,
    sort_order  INT          NOT NULL,
    done_at     TIMESTAMPTZ,
    UNIQUE (schedule_id, sort_order)
);
