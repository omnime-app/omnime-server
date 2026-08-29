-- 한 사용자가 같은 제공자의 계정을 여럿 연동할 수 있게 한다.
--
-- Slack 토큰은 워크스페이스 하나에만 통한다. 세 곳에 있는 사용자는 세 번 설치하고 토큰을 따로
-- 보관해야 하는데, (user_id, provider_key) 유니크가 걸려 있으면 두 번째 워크스페이스가 첫 번째를
-- 덮어쓴다. 사용자는 워크스페이스를 옮길 때마다 앞의 연동이 사라지는 것을 보게 된다.
--
-- external_account_id까지 넣어 넓힌다. 같은 계정을 다시 연동하면 여전히 그 행이 교체되고, 다른
-- 계정이면 새 행이 된다. Webex는 계정이 하나뿐이라 결과적으로 지금과 같게 동작한다.
ALTER TABLE integration_connections
    DROP CONSTRAINT integration_connections_user_id_provider_key_key;

ALTER TABLE integration_connections
    ADD CONSTRAINT integration_connections_user_provider_account_key
        UNIQUE (user_id, provider_key, external_account_id);

-- 연동이 여럿이면 목록에서 무엇이 무엇인지 구분할 이름이 필요하다("Slack · 회사" / "Slack · 사이드").
-- 제공자가 주지 않을 수 있으므로 NULL을 허용하고, 없으면 앱이 제공자 이름만 보여준다.
ALTER TABLE integration_connections
    ADD COLUMN account_label VARCHAR(255);

-- 다중 연결 가능 여부는 제공자의 성질이지 앱의 지식이 아니다. 앱에 하드코딩하면 제공자가 늘 때마다
-- 앱을 다시 내야 한다. 앱은 이 값으로 "연동하기"와 "계정 추가"를 다르게 그린다.
ALTER TABLE integration_providers
    ADD COLUMN supports_multiple BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE integration_providers SET supports_multiple = TRUE WHERE provider_key = 'slack';
