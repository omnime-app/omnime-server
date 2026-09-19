-- 서버가 외부 캘린더에서 한 방향으로 가져오는 계정. 첫 사례는 네이버 예약이다 — 네이버는 예약을 읽을 수
-- 있는 공개 API를 주지 않고 CalDAV만 열어 두어, 사용자의 아이디와 **애플리케이션 비밀번호**로 서버가
-- 직접 읽는다.
--
-- integration_connections에 넣지 않는 이유: 그 행은 OAuth 토큰을 갱신하며 들고 있는 자리이고, 연동 수
-- 상한·대화방·메시지 수신이 전부 그 행을 센다. 여기 행을 거기 넣으면 네이버 예약이 메신저 연동 한
-- 자리를 차지하고 연동 목록에 대화방 없는 줄로 뜬다. 여기에는 토큰 대신 자격과, 고른 캘린더, 마지막으로
-- 맞춘 시각이 있다.
CREATE TABLE calendar_import_accounts (
    id              UUID PRIMARY KEY,
    user_id         UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    provider_key    VARCHAR(32) NOT NULL REFERENCES integration_providers(provider_key),
    username        VARCHAR(255) NOT NULL,
    -- 애플리케이션 비밀번호. 연동 토큰과 같은 방식(AES-GCM, 암호문마다 새 IV)으로 암호화한다. 이 값
    -- 하나면 그 사람의 캘린더가 통째로 열린다.
    password        BYTEA NOT NULL,
    password_iv     BYTEA NOT NULL,
    -- 가져오는 캘린더. 이름은 화면과 일정의 출처 표시에 쓰고, 맞대 보는 일은 주소로 한다.
    calendar_url    VARCHAR(1024) NOT NULL,
    calendar_name   VARCHAR(255) NOT NULL,
    status          VARCHAR(32) NOT NULL,
    connected_at    TIMESTAMPTZ NOT NULL,
    last_synced_at  TIMESTAMPTZ,
    -- 동기화를 누가 집었는지. 주기 워커와 "지금 가져오기"가 같은 계정을 동시에 맞추면 같은 예약이 두 번
    -- 만들어진다. **엔티티에 매핑하지 않는다** — 저장 어댑터가 엔티티를 통째로 병합하므로, 매핑하면
    -- 저장이 이 값을 NULL로 되돌린다. 조건부 UPDATE로만 건드리고 푸는 일은 시각이 한다
    -- (integration_connections.refresh_claimed_until과 같은 방식).
    sync_claimed_until TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    -- 한 사람이 한 제공자에 계정 하나. 두 번째 연결은 첫 번째를 갈아 끼우는 재연결이다.
    UNIQUE (user_id, provider_key)
);

-- 주기 워커의 질의: 연결된 계정 중 오래 맞추지 않은 순.
CREATE INDEX idx_calendar_import_accounts_due
    ON calendar_import_accounts(last_synced_at NULLS FIRST)
    WHERE status = 'CONNECTED';

-- 네이버 예약. requirement_notice는 목록 행에 붙는 한 줄이다 — 연결하려면 네이버에서 먼저 해 둘 일이
-- 있다는 것을 누르기 전에 알린다. 이미 배포된 앱은 모르는 키를 "준비 중"으로 그린다.
INSERT INTO integration_providers (provider_key, display_name, kind, available, sort_order, requirement_notice) VALUES
    ('naver_calendar', '네이버 예약', 'CALENDAR', TRUE, 20, '2단계 인증·애플리케이션 비밀번호 필요');
