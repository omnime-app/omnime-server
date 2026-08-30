-- 소셜 로그인은 (provider, subject)로 계정을 식별한다. Apple 전용 컬럼을 걷어내고
-- 제공자별 신원을 별도 테이블로 옮긴다.
--
-- 이메일은 저장하지 않는다. 계정 병합에 쓰지 않기로 했고(Apple은 프라이빗 릴레이 주소를 준다),
-- 쓰지 않는 개인정보를 들고 있을 이유가 없다. 필요해지면 그때 컬럼을 추가한다.
ALTER TABLE users DROP COLUMN apple_subject;
ALTER TABLE users ADD COLUMN nickname VARCHAR(50) NOT NULL;

CREATE TABLE social_identities (
    id         UUID PRIMARY KEY,
    user_id    UUID NOT NULL REFERENCES users(id),
    provider   VARCHAR(16) NOT NULL,
    subject    VARCHAR(255) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (provider, subject)
);
