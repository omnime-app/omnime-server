-- 만료 시각이 없는 액세스 토큰을 저장할 수 있게 한다.
--
-- Slack은 token rotation을 켜지 않는 한 토큰 응답에 expires_in을 싣지 않고, 그렇게 받은 토큰은
-- 사용자가 연동을 끊거나 앱이 폐기하기 전까지 살아 있다. 만료가 없는 것이 정상 상태다.
--
-- NOT NULL로 두면 그런 연결을 아예 저장할 수 없고, 문서에 적힌 수명을 지어 넣으면 갱신할 리프레시
-- 토큰도 없는 연동이 갱신 대상이 되어 멀쩡한 상태에서 재동의로 떨어진다. refresh_token_expires_at이
-- 이미 같은 이유로 NULL을 허용한다.
ALTER TABLE integration_connections ALTER COLUMN access_token_expires_at DROP NOT NULL;
