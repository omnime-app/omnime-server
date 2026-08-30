-- 기기가 받은 푸시 수신 주소. 한 사용자가 기기를 여럿 쓰므로 users의 컬럼이 아니라 별도 테이블이다.
--
-- 제공자 중립이다. 지금 붙는 것은 iOS/APNs뿐이지만 안드로이드를 붙일 때 이 테이블을 그대로 쓴다.
-- provider를 컬럼으로 두지 않고 테이블을 apns 전용으로 만들면, FCM을 붙이는 날 발송 경로가 두 벌이
-- 되고 "이 사용자의 모든 기기"를 묻는 질의가 두 테이블을 합쳐야 한다.
CREATE TABLE push_device_tokens (
    id          UUID PRIMARY KEY,
    user_id     UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    -- APNS | FCM. 어느 호스트로 보내는지를 정한다. platform에서 유추하지 않는 이유는 둘이 일대일이
    -- 아니기 때문이다 — FCM은 iOS 토큰도 중계한다.
    provider    VARCHAR(16) NOT NULL,
    -- IOS | ANDROID. 발송 자체에는 쓰이지 않지만, 페이로드 모양과 통계가 이것으로 갈린다.
    platform    VARCHAR(16) NOT NULL,
    -- SANDBOX | PRODUCTION. 개발 빌드가 받은 토큰은 APNs sandbox 호스트로만 통하고 TestFlight/App
    -- Store 빌드의 토큰은 production 호스트로만 통한다. 섞으면 BadDeviceToken이 돌아올 뿐 기기에는
    -- 아무 일도 일어나지 않아, 로그를 보지 않는 한 "그냥 안 오는" 것으로 보인다. 토큰마다 기록한다.
    environment VARCHAR(16) NOT NULL,
    -- APNs 토큰은 16진 64자, FCM 토큰은 그보다 길고 길이가 고정이 아니다. 넉넉히 잡는다.
    token       VARCHAR(512) NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    -- 등록·재등록마다 갱신된다. 앱을 지운 기기의 토큰은 제공자가 알려 주기 전까지 우리 쪽에서
    -- 멀쩡해 보이므로, 오래 다시 오지 않은 행을 지우는 근거는 이 시각 하나다.
    last_seen_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    -- 유일성의 축은 사용자가 아니라 (제공자, 토큰)이다. 토큰은 제공자가 그 기기의 그 앱 설치에 발급한
    -- 주소이고, 같은 값이 두 사람 앞으로 동시에 존재할 수 없다.
    --
    -- user_id를 키에 넣으면 로그아웃하고 다른 계정으로 로그인한 기기가 같은 토큰으로 행을 하나 더
    -- 만든다. 그러면 앞 계정 앞으로 온 알림이 지금 쓰는 사람 기기에 그대로 뜬다. 이 키라면 재등록이
    -- 소유자를 옮기는 UPDATE가 되어 앞 계정의 수신이 그 자리에서 끊긴다 — 앱이 로그아웃 시 등록
    -- 해제를 놓쳐도 마지막 방어선이 남는다.
    --
    -- provider가 함께 있는 이유는 토큰 문자열이 제공자 안에서만 유일하기 때문이다. APNs 토큰과 FCM
    -- 토큰이 우연히 같을 일은 없지만, 그것을 우연에 기대지 않는다.
    UNIQUE (provider, token)
);

-- 발송이 여는 유일한 질의는 "이 사용자의 이 제공자 토큰 전부"다.
CREATE INDEX idx_push_device_tokens_user_provider ON push_device_tokens(user_id, provider);

-- 이 테이블이 담지 않는 것: 알림 종류별 수신 설정(지금은 notification_settings.push_enabled 하나가
-- 마스터 스위치다), 발송 이력, 실패 재시도 큐. 셋 다 보낼 것이 정해진 뒤에 모양이 나온다.
