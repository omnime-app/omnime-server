-- 주기적인 토큰 터치가 여는 질의를 위한 인덱스.
--
-- 그 질의는 "지금 붙어 있고(CONNECTED) 액세스 토큰 만료가 곧 닥치는" 연동을 만료가 이른 순으로
-- 몇 개만 가져간다. 상한이 있어 결과는 언제나 작지만, 인덱스가 없으면 그 몇 개를 고르려고 매 회차
-- 연동 전체를 훑는다 — 이 질의는 사용자가 아니라 타이머가 부르므로 연동 수가 늘어도 한 회차가
-- 무거워지지 않아야 한다.
--
-- 부분 인덱스로 두지 않는다. status가 바인드 파라미터로 들어가 플래너가 WHERE 절과 부분 인덱스의
-- 조건이 같다는 것을 계획 시점에 증명하지 못한다. 선두 컬럼으로 두면 그 문제가 없다.
-- 만료가 없는 토큰(Slack 기본 발급)은 access_token_expires_at이 NULL이라 어차피 <= 비교에서 빠진다.
CREATE INDEX idx_integration_connections_refresh_due
    ON integration_connections (status, access_token_expires_at);
