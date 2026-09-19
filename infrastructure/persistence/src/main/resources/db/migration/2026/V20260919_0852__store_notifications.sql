-- 구독 하나의 앞날. 거래(store_purchases)는 지난 결제의 기록이고, 이것은 다음 결제가 어떻게 될지다 —
-- 해지 예정인지(자동 갱신 꺼짐), 결제 실패 유예가 언제 끝나는지. Apple 서버 알림이 채운다.
CREATE TABLE store_subscription_states (
    original_transaction_id TEXT PRIMARY KEY,
    user_id                 UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    auto_renew              BOOLEAN NOT NULL,
    -- 결제가 실패했지만 계속 쓸 수 있는 유예의 끝. 이때까지는 기간이 지나도 Plus다.
    grace_period_expires_at TIMESTAMPTZ,
    -- 알림은 순서를 보장하지 않는다. 더 옛날에 서명된 소식이 새 상태를 덮지 않게 한다.
    signed_at               TIMESTAMPTZ,
    updated_at              TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_store_subscription_states_user ON store_subscription_states (user_id);

-- 받은 Apple 서버 알림. Apple은 200을 받지 못하면 같은 알림을 다시 보낸다 — 알림 ID로 한 번만 처리한다.
-- 관리 콘솔이 "이 사람의 구독에 무슨 일이 있었나"를 보여 주는 이력이기도 하다.
CREATE TABLE store_notifications (
    notification_id         TEXT PRIMARY KEY,
    type                    VARCHAR(48) NOT NULL,
    subtype                 VARCHAR(48),
    environment             VARCHAR(16) NOT NULL CHECK (environment IN ('PRODUCTION', 'SANDBOX')),
    original_transaction_id TEXT,
    -- 누구의 것인지. 앱이 거래를 보내기 전에 온 알림이면 모른다. 계정이 지워지면 이력은 남기고 주인만 비운다.
    user_id                 UUID REFERENCES users(id) ON DELETE SET NULL,
    outcome                 VARCHAR(16),
    signed_at               TIMESTAMPTZ,
    received_at             TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_store_notifications_user ON store_notifications (user_id, received_at DESC);
