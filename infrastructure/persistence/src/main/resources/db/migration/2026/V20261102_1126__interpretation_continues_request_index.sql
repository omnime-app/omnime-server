-- 이어 찾은 앞 요청 링크(continues_request_id)에 부분 조건 없는 색인을 단다(2026-11-02 출시 전 점검).
-- 이 칸의 외래 키는 ON DELETE SET NULL이라 요청 줄을 지울 때마다 "이 요청을 가리키는 줄"을 찾는다. 지금 있는 색인
-- ux_interpretation_jobs_continues_once는 부분 색인(WHERE continues_request_id IS NOT NULL AND status <> 'FAILED')이라 그 조회가
-- 쓰지 못하고 interpretation_jobs 전체를 훑는다. 유일 색인은 "한 번만 잇는다" 판정용으로 그대로 둔다.
--
-- CONCURRENTLY를 쓰지 않는다 — Flyway는 트랜잭션 안에서 돌고, 이 저장소에서 CONCURRENTLY 마이그레이션은 Flyway의 잠금 아래에서 멈췄다.
-- 표가 작고 거의 모든 값이 NULL이라 색인 만들기의 쓰기 잠금은 짧다.
CREATE INDEX ix_interpretation_jobs_continues_request_id
    ON interpretation_jobs (continues_request_id);
