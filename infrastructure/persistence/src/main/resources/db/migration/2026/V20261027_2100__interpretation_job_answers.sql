-- 요청마다 에이전트가 한 말 답. AI 대화가 제안 카드 위에 말풍선으로 그린다. 해석 길의 요청에는 행이 없다 — 그쪽 문장은 앱이 값으로 만든다.
-- 본문은 일정 내용을 말하니 잠근다. user_id는 대화 목록이 그 사람 것만 읽게 거르는 칸이다(작업 행과 같은 값).
CREATE TABLE interpretation_job_answers (
    job_id     UUID PRIMARY KEY REFERENCES interpretation_jobs(id) ON DELETE CASCADE,
    user_id    UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    answer_enc BYTEA NOT NULL
);
