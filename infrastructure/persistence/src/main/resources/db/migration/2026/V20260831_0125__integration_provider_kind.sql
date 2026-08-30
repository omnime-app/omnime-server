-- 연동 제공자 카탈로그에 종류를 더하고, 애플 기본 캘린더를 그 카탈로그에 등록한다.
--
-- 지금까지 이 테이블은 메신저 전용이었다. 캘린더 동기화가 붙으면서 "일정 정보가 들어오는 외부 경로"가
-- 메신저 말고도 생겼고, 그 목록을 서버가 소유해야 하는 이유는 메신저와 똑같다 — 제공자를 늘리면서
-- 앱을 새로 내보내지 않기 위해서다. 그래서 테이블을 새로 만들지 않고 같은 카탈로그에 종류를 붙인다.
--
-- 종류를 나누는 것은 저장이 아니라 **화면**이 다르기 때문이다. 연동하기 화면은 메신저를 고르는 곳이고
-- 캘린더 동기화 설정은 다른 화면이다. 한 목록으로 내려보내면 두 화면이 서로의 항목을 걸러야 한다.
ALTER TABLE integration_providers
    ADD COLUMN kind VARCHAR(16) NOT NULL DEFAULT 'MESSENGER';

-- 기존 세 행은 전부 메신저다. DEFAULT가 이미 채웠으므로 UPDATE는 없다.

-- 애플 기본 캘린더. 다른 제공자와 달리 OAuth 연결(integration_connections)이 없다 — 캘린더를 읽는
-- 주체가 서버가 아니라 **기기**이고, EventKit 권한은 기기 안에서만 통해 서버로 가져올 토큰이 없다.
-- 그래서 available은 "연결 버튼을 눌러도 된다"가 아니라 "앱이 이 제공자를 쓸 수 있다"는 뜻이다.
-- 연동하기 화면은 kind로 걸러 이 행을 보지 않으므로 없는 OAuth 설정을 누를 경로도 없다.
--
-- 구글·아웃룩 캘린더는 같은 kind로 이 목록에 들어오되 그쪽은 서버가 토큰으로 읽으므로
-- integration_connections를 갖는다. kind는 "무엇인가"이고 연결의 유무는 "누가 읽는가"다 —
-- 두 가지를 한 컬럼에 섞지 않는다.
--
-- sort_order는 메신저(0~2) 뒤에 둔다. 목록은 kind로 나뉘어 나가지만 정렬은 테이블 전체가 한 축이라
-- 겹치지 않게 떨어뜨려 둔다.
INSERT INTO integration_providers (provider_key, display_name, kind, available, sort_order) VALUES
    ('apple_local', 'Apple 캘린더', 'CALENDAR', TRUE, 10);
