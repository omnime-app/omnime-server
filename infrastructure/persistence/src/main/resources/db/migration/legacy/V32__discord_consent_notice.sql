-- Discord 연동 전에 미리 알릴 것을 카탈로그에 넣는다.
--
-- Discord는 메시지를 받는 경로가 Gateway(WebSocket)뿐이고 거기에는 봇만 붙는다. 그래서 연동은 서버를
-- 하나 고르고 그 서버에 우리 봇을 넣는 일이 된다. Slack이 워크스페이스에 앱을 설치하는 것과 같은
-- 모양이지만, Discord는 동의 화면에 서버 선택기가 뜨고 그 서버의 다른 사람들에게도 봇이 보인다.
-- 이걸 모른 채 누르면 "왜 서버를 고르라고 하지"에서 멈춘다.
--
-- 채널은 봇이 들어간 뒤에 목록에서 고른다. 봇이 볼 수 없는 채널은 목록에 나오지 않는다.
UPDATE integration_providers
SET consent_notice = '고른 서버에 Omnime 봇이 들어가요. 봇이 볼 수 있는 채널만 목록에 보이고, 거기서 원하는 채널을 골라요.'
WHERE provider_key = 'discord';

-- available은 건드리지 않는다. 이 값은 설정에서 파생되지 않고 DB에 고정된 값이라
-- integration.oauth.discord.enabled와 별개의 스위치다. 자격 증명이 비어 있는 지금 여기만 켜면
-- StartIntegrationAuthorization의 available 검사는 통과하고 그다음 IntegrationProperties.provider가
-- IllegalStateException으로 터진다 — 앱에는 연결 버튼이 멀쩡히 보이다가 누르는 순간 500이 된다.
-- "준비 중"으로 남겨 두는 편이 낫고, 켜는 것은 Discord 앱을 만들어 값을 채우는 커밋의 일이다.
