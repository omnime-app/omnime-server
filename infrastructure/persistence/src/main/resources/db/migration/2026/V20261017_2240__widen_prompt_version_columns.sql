-- 지시문 판 이름을 넣는 칸을 넓힌다. 길 고르기(보기 고르기 모델)를 탄 요청은 질문 넷의 판 이름을 "+"로 이어 붙여(약 95자, 추가
-- 지시문까지 더하면 그 이상) 기록하는데 칸이 64자라 제안 저장이 실패했다(2026-10-17 운영, value too long for type character
-- varying(64)). Postgres에서 varchar 길이를 늘리는 것은 표를 다시 쓰지 않는다.
ALTER TABLE interpretations ALTER COLUMN prompt_version TYPE VARCHAR(512);
ALTER TABLE ai_usage_records ALTER COLUMN prompt TYPE VARCHAR(512);
ALTER TABLE proposal_category_recommendations ALTER COLUMN prompt_version TYPE VARCHAR(512);
