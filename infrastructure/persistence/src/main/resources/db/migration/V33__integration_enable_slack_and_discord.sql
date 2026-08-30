-- 카탈로그에서 Slack과 Discord를 켠다.
--
-- Slack은 새로 켜는 것이 아니라 어긋난 것을 바로잡는 것이다. V21의 최초 INSERT가 slack을 FALSE로
-- 넣었고 그 뒤로 켜는 마이그레이션이 없는데, 로컬 DB에서는 TRUE다 — 누군가 손으로 UPDATE했다.
-- Slack 연동은 실제로 동작하고 사용자가 워크스페이스 두 개를 붙여 쓰고 있으므로, 지금 상태에서
-- 새 환경에 배포하면 마이그레이션만 적용된 그 DB에서 Slack이 "준비 중"으로 뜬다. 로컬에서만 되는
-- 상태라 아무도 눈치채지 못한다. 손으로 만든 사실을 마이그레이션으로 되돌려 놓는다.
--
-- Discord는 V32가 예고한 시점이 온 것이다. V32는 "켜는 것은 Discord 앱을 만들어 값을 채우는
-- 커밋의 일"이라고 남겼고, 이제 앱이 만들어져 DISCORD_CLIENT_ID / DISCORD_CLIENT_SECRET /
-- DISCORD_REDIRECT_URI / DISCORD_BOT_TOKEN / DISCORD_ENABLED가 채워졌다.
--
-- 주의: available은 설정에서 파생되지 않는 DB 고정값이라 이 마이그레이션은 모든 환경에서 켠다.
-- integration.oauth.<key>.enabled와 자격 증명은 환경마다 다르지만 이 값은 그렇지 않다. 그래서
-- SLACK_ENABLED / DISCORD_ENABLED가 꺼져 있거나 client-id·client-secret·redirect-uri가 비어 있는
-- 환경에서는 V32가 경고한 그 상황이 그대로 벌어진다 — StartIntegrationAuthorization의 available
-- 검사는 통과하고 그다음 IntegrationProperties.provider가 IllegalStateException으로 터져서, 앱에는
-- 연결 버튼이 멀쩡히 보이다가 누르는 순간 500이 된다. 환경을 새로 만드는 사람은 이 마이그레이션을
-- 적용하기 전에 두 제공자의 자격 증명과 enabled를 먼저 채워야 한다.
UPDATE integration_providers
SET available = TRUE,
    updated_at = NOW()
WHERE provider_key IN ('slack', 'discord');
