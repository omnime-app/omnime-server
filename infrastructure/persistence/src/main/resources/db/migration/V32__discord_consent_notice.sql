-- Discord 연동 전에 미리 알릴 것을 카탈로그에 넣는다.
--
-- Discord에서 user OAuth 토큰으로 얻을 수 있는 "사용자가 속한 곳"은 길드(서버) 목록뿐이다. 채널
-- 목록을 여는 OAuth 스코프가 문서의 스코프 표에 없고, 그 엔드포인트는 봇과 VIEW_CHANNEL 권한의
-- 말로만 설명된다. 그래서 방 = 길드이고, 사용자는 채널이 아니라 서버를 고른다. 이걸 모른 채 연동한
-- 사람은 채널 목록이 안 나오는 것을 고장으로 읽는다.
UPDATE integration_providers
SET consent_notice = '서버(길드) 단위로 연결돼요. 채널을 하나씩 고르는 건 아직 안 돼요.'
WHERE provider_key = 'discord';

-- available은 건드리지 않는다. 이 값은 설정에서 파생되지 않고 DB에 고정된 값이라
-- integration.oauth.discord.enabled와 별개의 스위치다. 자격 증명이 비어 있는 지금 여기만 켜면
-- StartIntegrationAuthorization의 available 검사는 통과하고 그다음 IntegrationProperties.provider가
-- IllegalStateException으로 터진다 — 앱에는 연결 버튼이 멀쩡히 보이다가 누르는 순간 500이 된다.
-- "준비 중"으로 남겨 두는 편이 낫고, 켜는 것은 Discord 앱을 만들어 값을 채우는 커밋의 일이다.
