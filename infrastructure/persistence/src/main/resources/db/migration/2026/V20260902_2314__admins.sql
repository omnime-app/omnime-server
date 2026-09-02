-- 관리자는 사용자와 같은 테이블에 두지 않는다.
--
-- users는 소셜 로그인으로만 만들어지고 비밀번호 컬럼이 없다. 거기에 role 하나를 얹으면 두 가지가
-- 한꺼번에 무너진다 — 사용자 가입 경로가 관리자 계정을 만들 수 있는 경로가 되고, 사용자 탈퇴의
-- ON DELETE CASCADE가 관리자 이력까지 함께 지운다. 신원 체계를 갈라 두면 둘 다 생기지 않는다.
CREATE TABLE admins (
    id                UUID PRIMARY KEY,
    email             VARCHAR(320) NOT NULL,
    -- bcrypt. 관리자에게는 소셜 로그인을 붙이지 않는다 — 제공자 계정 하나가 넘어가면 관리 콘솔이
    -- 함께 넘어가고, 그 제공자의 2단계 인증 정책을 우리가 정할 수 없다.
    password_hash     VARCHAR(255) NOT NULL,
    -- OWNER | OPERATOR | VIEWER. VIEWER는 읽기만, OPERATOR는 운영 쓰기까지, OWNER는 계정 관리까지.
    role              VARCHAR(16) NOT NULL,
    -- ACTIVE | SUSPENDED. 계정을 지우지 않고 막는다. 지우면 감사 로그의 admin_id가 갈 곳을 잃는다.
    status            VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    last_signed_in_at TIMESTAMPTZ,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 대소문자를 접어 유일하게 만든다. 애플리케이션도 저장 전에 소문자로 접지만, 그 경로를 거치지 않고
-- 들어온 값까지 막는 자리는 여기다 — users.nickname에 이미 같은 판단을 내려 뒀다.
CREATE UNIQUE INDEX ux_admins_email ON admins (lower(email));

-- 관리자 화면은 남의 개인정보를 여는 화면이다. 무엇을 열었는지가 남지 않으면, 사고가 났을 때
-- 무엇이 새어 나갔는지 말할 수 없다.
--
-- 이 테이블은 admins를 참조하지만 CASCADE를 걸지 않는다. 관리자를 지워서 그가 한 일을 지울 수
-- 있으면 감사 로그가 아니다. 그래서 계정은 status로만 막는다.
CREATE TABLE admin_audit_logs (
    id          UUID PRIMARY KEY,
    admin_id    UUID NOT NULL REFERENCES admins(id),
    -- SIGN_IN | VIEW_USER | VIEW_JOB_INPUT | ANSWER_INQUIRY | PUBLISH_NOTICE 등.
    action      VARCHAR(64) NOT NULL,
    -- 대상이 없는 행동(SIGN_IN)도 있으므로 둘 다 NULL을 허용한다.
    target_type VARCHAR(32),
    target_id   UUID,
    -- INET이 아니라 문자열이다. JPA가 INET을 다루려면 전용 타입 매핑이 필요한데, 이 값으로 대역
    -- 질의를 할 계획이 없다. IPv6 최대 표기 길이가 45자다.
    ip          VARCHAR(45),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 열람 이력은 "이 관리자가 최근에 무엇을 봤나"로만 읽는다. 그 질의 하나에 맞춘 인덱스다.
CREATE INDEX idx_admin_audit_admin_created ON admin_audit_logs(admin_id, created_at DESC);
