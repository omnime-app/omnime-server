-- 약관 동의 이력. 법적으로 동의 시각과 동의한 약관 버전을 남겨야 하므로 덮어쓰지 않고 append한다.
-- 철회했다가 다시 동의한 이력도 그대로 남는다. 조회는 애플리케이션이 타입별 최신 행만 골라 돌려준다.
-- 회원 탈퇴 시 함께 지워져야 하므로 V4/V8과 같은 방식으로 ON DELETE CASCADE를 건다.
CREATE TABLE user_consents (
    id             UUID PRIMARY KEY,
    user_id        UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    type           VARCHAR(32) NOT NULL,
    agreed         BOOLEAN NOT NULL,
    policy_version VARCHAR(32),
    agreed_at      TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_user_consents_user_type_agreed_at
    ON user_consents(user_id, type, agreed_at DESC);
