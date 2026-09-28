-- 메신저에서 저절로 읽은 해석인지. 한 달 AI 비용 예산은 메신저 자동 분석만 거르는데, 그 비용이 사용자가 보낸 요청과
-- 비교해 얼마인지를 이 칸으로 가른다.
ALTER TABLE ai_usage_records ADD COLUMN automatic BOOLEAN NOT NULL DEFAULT FALSE;
