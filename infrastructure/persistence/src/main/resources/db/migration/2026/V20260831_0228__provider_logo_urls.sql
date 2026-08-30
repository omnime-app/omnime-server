-- 앱이 provider.logoURL로 원격 로고를 그리는데 logo_url이 전부 NULL이라 자리표시자만 보였다.
-- 번들에 슬랙·웹엑스·디스코드 아이콘이 없다 — 브랜드 자산을 앱에 넣으면 서비스가 늘 때마다 앱을
-- 다시 내야 해서 처음부터 서버가 주도록 설계돼 있었고, 채우기만 남아 있었다.
--
-- 전체 URL을 넣는다. 키만 넣고 서버가 조립하는 방법도 있지만 제공자가 다섯 남짓이라, 도메인이
-- 바뀌면 이 행들을 다시 쓰는 마이그레이션 하나가 조립 코드보다 싸다.
--
-- 공개 버킷(omnime-public)에 있다. R2는 객체 단위 ACL이 없고 공개 여부가 버킷 단위라 사용자
-- 업로드가 든 비공개 버킷과 섞을 수 없다.
--
-- slack만 다른 소스다. Simple Icons에서 2025-11에 제거돼(사유 불명) 그 소스를 쓰지 않았고, 공식
-- 자산은 Salesforce Widen 뒤라 자동으로 받을 수 없어 사용자가 공식 마크를 직접 줬다.
-- 셋과 달리 흰 타일에 원본 색 그대로 올렸다 — 공식 마크는 색을 바꾸면 안 된다.

UPDATE integration_providers
SET logo_url = 'https://pub-ec1009c7a53346a4b4796b1a06ec5cb1.r2.dev/providers/discord.png'
WHERE provider_key = 'discord';

UPDATE integration_providers
SET logo_url = 'https://pub-ec1009c7a53346a4b4796b1a06ec5cb1.r2.dev/providers/webex.png'
WHERE provider_key = 'webex';

UPDATE integration_providers
SET logo_url = 'https://pub-ec1009c7a53346a4b4796b1a06ec5cb1.r2.dev/providers/apple_local.png'
WHERE provider_key = 'apple_local';

UPDATE integration_providers
SET logo_url = 'https://pub-ec1009c7a53346a4b4796b1a06ec5cb1.r2.dev/providers/slack.png'
WHERE provider_key = 'slack';
