-- 일정 자동화 설정. 재정의를 별도 테이블로 두는 이유는 입력 소스 종류가 늘어날 때마다
-- automation_settings에 컬럼을 추가하지 않기 위해서다(WEBEX/SLACK/DISCORD/IMAGE/TEXT/AUDIO 이후
-- 소스가 늘어도 이 테이블만 행이 늘어난다). 회원 탈퇴 시 함께 지워져야 하므로 V4/V8과 같은 방식으로
-- ON DELETE CASCADE를 건다.
CREATE TABLE automation_settings (
    user_id            UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    default_mode       VARCHAR(16) NOT NULL,
    minimum_confidence DOUBLE PRECISION NOT NULL,
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE automation_source_overrides (
    user_id     UUID NOT NULL REFERENCES automation_settings(user_id) ON DELETE CASCADE,
    source_kind VARCHAR(16) NOT NULL,
    mode        VARCHAR(16) NOT NULL,
    PRIMARY KEY (user_id, source_kind)
);
