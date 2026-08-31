-- 재시도한 요청이 무엇의 재시도인지. 재시도는 새 잡을 만들고 원본은 그대로 남으므로, 이 링크가
-- 없으면 기록에 비슷한 원문 두 줄이 나란히 쌓였을 때 무엇이 무엇의 재시도인지 알 방법이 없다.
--
-- 원본이 지워져도 재시도한 요청 자체는 남아야 하므로 SET NULL이다. 링크를 잃을 뿐 요청이 사라질
-- 이유는 없다.
ALTER TABLE interpretation_jobs
    ADD COLUMN retried_from_job_id UUID REFERENCES interpretation_jobs(id) ON DELETE SET NULL;

-- 한 요청의 재시도들을 모을 때 쓴다. 재시도가 없는 잡이 대다수라 부분 인덱스로 둔다.
CREATE INDEX idx_interpretation_jobs_retried_from
    ON interpretation_jobs(retried_from_job_id)
    WHERE retried_from_job_id IS NOT NULL;
