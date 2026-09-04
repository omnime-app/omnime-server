-- 원본 하나에 살아 있는 재시도는 하나뿐이다.
--
-- 이 규칙은 지금까지 애플리케이션이 미리 읽어 보는 것으로만 지켜졌다(findAlreadyRetried).
-- 방금 읽은 값을 보는 검사라 동시에 온 여덟 개가 모두 통과했고, 그때마다 잡이 하나씩 만들어져
-- 모델을 여덟 번 불렀다 — 사용자가 화면을 여러 번 두드리기만 해도 그렇게 된다. 판정을 DB로 내린다.
--
-- **빈손으로 끝난 재시도는 자리를 비운다.** NO_SCHEDULE / FAILED를 조건에서 빼는 이유이고,
-- findAlreadyRetried가 세는 범위와 정확히 같다. 결과를 못 받은 사용자에게 힌트를 새로 적어 다시
-- 보낼 기회까지 막으면, 아무것도 얻지 못한 채 길만 잃는다.
--
-- 부분 인덱스의 조건에 status가 들어가므로, 재시도가 끝나면서 상태가 바뀌면 인덱스 항목이 저절로
-- 빠진다. 앞서 만든 idx_interpretation_jobs_retried_from은 상태를 가리지 않는 조회가 쓰므로 남긴다.
CREATE UNIQUE INDEX idx_interpretation_jobs_retry_once
    ON interpretation_jobs(retried_from_job_id)
    WHERE retried_from_job_id IS NOT NULL
      AND status NOT IN ('NO_SCHEDULE', 'FAILED');
