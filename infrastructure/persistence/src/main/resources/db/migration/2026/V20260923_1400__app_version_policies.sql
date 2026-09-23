-- 앱이 켜질 때 묻는 버전 정책. minimum보다 낮은 앱은 업데이트 화면으로 막히고, latest보다 낮은 앱은 새 버전 안내를
-- 한 번 받는다.
--
-- **서버 설정이 아니라 표에 둔다.** 배포마다 바뀌는 값인데 설정(Secret Manager)에 두면 바꿀 때마다 서버를 다시
-- 띄워야 한다. 비밀도 아니다. 관리 콘솔에서 고치면 다음에 앱이 물을 때 곧바로 적용된다.
--
-- 행은 여기서만 만든다. 콘솔은 고치기만 한다 — 플랫폼 이름을 콘솔에서 지어내면 앱이 묻는 이름과 어긋난다.
-- 0.0.0은 아무도 막지 않고 아무에게도 알리지 않는다.
CREATE TABLE app_version_policies (
    platform        VARCHAR(16) PRIMARY KEY CHECK (platform ~ '^[a-z]+$'),
    minimum_version VARCHAR(16) NOT NULL CHECK (minimum_version ~ '^[0-9]{1,4}(\.[0-9]{1,4}){0,2}$'),
    latest_version  VARCHAR(16) NOT NULL CHECK (latest_version ~ '^[0-9]{1,4}(\.[0-9]{1,4}){0,2}$'),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

INSERT INTO app_version_policies (platform, minimum_version, latest_version) VALUES ('ios', '0.0.0', '0.0.0');
