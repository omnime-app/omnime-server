-- 외부 서비스 연동 1단계: 제공자 카탈로그, OAuth 인가 흐름, 연결과 토큰.

-- 카탈로그를 서버가 소유하면 새 서비스를 붙일 때 앱을 새로 내보내지 않아도 된다. 클라이언트는 모르는
-- 키를 "준비 중"으로 그리므로 행을 더하는 것만으로 안전하다.
CREATE TABLE integration_providers (
    provider_key VARCHAR(32) PRIMARY KEY,
    display_name VARCHAR(64) NOT NULL,
    logo_url     VARCHAR(512),
    available    BOOLEAN NOT NULL DEFAULT FALSE,
    sort_order   INT NOT NULL DEFAULT 0,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- logo_url은 비워 둔다. 실제 브랜드 자산 주소가 정해지면 UPDATE 한 번으로 채운다. 없는 주소를
-- 지어 넣으면 앱에서 깨진 이미지가 뜬다.
INSERT INTO integration_providers (provider_key, display_name, available, sort_order) VALUES
    ('webex',   'Webex',   TRUE,  0),
    ('slack',   'Slack',   FALSE, 1),
    ('discord', 'Discord', FALSE, 2);

-- 시작한 인가 흐름을 콜백까지 붙잡아 둔다. state는 한 번만 쓰이고, 소비는 DELETE의 적용 행 수로
-- 판정한다 — 조회 후 삭제로 나누면 같은 state로 동시에 들어온 두 콜백이 둘 다 통과한다.
--
-- code_verifier는 암호화하지 않는다. 수명이 분 단위이고, 함께 도착하는 일회용 authorization code
-- 없이는 아무것도 할 수 없는 값이다. 토큰과 같은 수준의 자산이 아니다.
CREATE TABLE integration_authorization_requests (
    state         VARCHAR(64) PRIMARY KEY,
    user_id       UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    provider_key  VARCHAR(32) NOT NULL REFERENCES integration_providers(provider_key),
    code_verifier VARCHAR(128) NOT NULL,
    expires_at    TIMESTAMPTZ NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_integration_auth_requests_expires_at ON integration_authorization_requests(expires_at);

-- 토큰은 애플리케이션에서 AES-256-GCM으로 암호화해 넣는다. DB 덤프 하나로 사용자의 메신저 계정
-- 권한이 통째로 새지 않게 하기 위해서다. IV는 암호문마다 새로 만들어 함께 저장한다 — 같은 키로 IV를
-- 재사용하면 GCM의 보증이 무너진다.
--
-- 만료 시각은 토큰 응답의 expires_in / refresh_token_expires_in으로 계산한 값이다. 제공자 문서의
-- "보통 14일/90일"을 스키마나 코드에 박지 않는다. refresh_token_expires_at이 NULL이면 제공자가
-- 리프레시 토큰 수명을 알려 주지 않았다는 뜻이고, 만료로 단정하지 않는다.
CREATE TABLE integration_connections (
    id                       UUID PRIMARY KEY,
    user_id                  UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    provider_key             VARCHAR(32) NOT NULL REFERENCES integration_providers(provider_key),
    external_account_id      VARCHAR(255) NOT NULL,
    email                    VARCHAR(255),
    status                   VARCHAR(32) NOT NULL,
    access_token             BYTEA NOT NULL,
    access_token_iv          BYTEA NOT NULL,
    refresh_token            BYTEA,
    refresh_token_iv         BYTEA,
    access_token_expires_at  TIMESTAMPTZ NOT NULL,
    refresh_token_expires_at TIMESTAMPTZ,
    connected_at             TIMESTAMPTZ NOT NULL,
    created_at               TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at               TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    -- 사용자당 제공자 하나. 다시 연결하면 새 행을 만들지 않고 있던 행을 갈아 끼운다.
    UNIQUE (user_id, provider_key)
);

CREATE INDEX idx_integration_connections_user ON integration_connections(user_id, connected_at);
