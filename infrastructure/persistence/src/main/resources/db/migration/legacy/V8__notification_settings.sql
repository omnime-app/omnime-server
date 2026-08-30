-- 사용자별 푸시 알림 설정. 마케팅 수신 동의는 정보통신망법상 동의/철회 시각을 남겨야 해서
-- marketing_agreed_at을 따로 둔다. 회원 탈퇴 시 함께 지워져야 하므로 V4와 같은 방식으로
-- ON DELETE CASCADE를 건다.
CREATE TABLE notification_settings (
    user_id                   UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    schedule_reminder_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    ai_suggestion_enabled     BOOLEAN NOT NULL DEFAULT TRUE,
    marketing_enabled         BOOLEAN NOT NULL DEFAULT FALSE,
    marketing_agreed_at       TIMESTAMPTZ,
    updated_at                TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
