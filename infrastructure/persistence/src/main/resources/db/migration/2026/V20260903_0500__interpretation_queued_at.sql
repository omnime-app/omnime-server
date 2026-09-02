-- 사용자가 기다리기 시작한 때. 만든 때와 갈라 두는 이유는 보류가 생기면서 둘이 같지 않게 됐기 때문이다.
--
-- 시간 예산(job-deadline)이 재려는 것은 "사용자가 얼마나 기다렸나"인데, 그것을 created_at으로 재고
-- 있었다. 8월에 붙잡힌 요청을 9월에 보관함에서 풀면 created_at은 그대로 8월이라 그 잡은 큐에 들어가는
-- 순간 이미 한 달 늙어 있고, 바로 다음 스윕이 TIMED_OUT으로 끝낸다 -- 사용자는 한도 한 칸을 쓰고
-- 실패만 받는다.
--
-- HELD는 이 값이 비어 있다. 아무도 기다리고 있지 않기 때문이고, 그래서 만료 조회가 상태 목록에
-- 기대지 않고도 보류를 건드리지 않는다.
ALTER TABLE interpretation_jobs ADD COLUMN queued_at timestamptz;

-- 기존 행은 만든 때가 곧 기다리기 시작한 때다. 보류는 이 마이그레이션 이전에 존재한 적이 없다.
UPDATE interpretation_jobs SET queued_at = created_at;

CREATE INDEX idx_interpretation_jobs_queued
    ON interpretation_jobs (queued_at)
 WHERE status IN ('PENDING', 'RUNNING');
