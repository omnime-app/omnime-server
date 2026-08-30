-- 제공자마다 연동 전에 미리 알려야 할 것이 다르다. Slack은 워크스페이스에 앱이 설치되고 회사 정책에
-- 따라 관리자 승인이 필요할 수 있는데, 그걸 모른 채 누른 사용자는 승인 대기 중인 상태를 고장으로
-- 읽는다. Webex는 알릴 것이 없어 비워 둔다.
--
-- 앱에 문구를 박지 않는 이유는 카탈로그를 서버가 갖는 이유와 같다. 제공자가 정책을 바꾸거나 표현을
-- 다듬을 때 앱을 새로 배포하게 만들지 않는다.
ALTER TABLE integration_providers ADD COLUMN consent_notice TEXT;

UPDATE integration_providers
SET consent_notice = '연동하면 고른 Slack 워크스페이스에 Omnime 앱이 설치돼요. 회사 정책에 따라 관리자 승인이 필요할 수 있고, 그때는 승인이 끝난 뒤에 연동이 완료돼요.'
WHERE provider_key = 'slack';
