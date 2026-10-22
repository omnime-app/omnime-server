-- AI 대화 입력창에서 고른 모임·일정의 이름표. [{"kind":"TEAM","id":"…","occurrenceDate":null,"start":0,"length":6}] JSON 배열이다.
-- id와 글 안의 자리뿐이라 잠그지 않는다 — 이름은 잠긴 text_enc의 그 자리에 있다. 원소로 질의할 일이 없어 object_keys처럼
-- 글 칸에 둔다. 고르지 않은 말은 비어 있다.
ALTER TABLE interpretation_job_messages ADD COLUMN mentions TEXT;
