-- 새 여정 제안이 코스를 담는다. 전에는 코스를 메모 줄로 옮겼다.
--
--   proposed_course_enc        코스 줄들 — [{day, time, title, location}] JSON. 사용자가 말한 곳이라 봉인한다. 여정 제안에만 있다.
--   proposed_course_truncated  모델이 상한(interpretation.max-course-stops)보다 많은 곳을 말해 앞의 것만 남겼는지.
--
-- 옛 행은 코스가 없고 잘리지 않은 것으로 읽힌다.
ALTER TABLE interpretations
    ADD COLUMN proposed_course_enc BYTEA,
    ADD COLUMN proposed_course_truncated BOOLEAN NOT NULL DEFAULT FALSE;
