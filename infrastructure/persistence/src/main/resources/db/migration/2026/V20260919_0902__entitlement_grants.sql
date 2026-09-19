-- 관리자가 기한을 정해 준 권한(Plus 또는 광고 제거). 결제 문의를 풀 때 쓴다 — 결제는 됐는데 반영이 늦은
-- 사람, 장애로 쓰지 못한 기간을 돌려주는 경우.
--
-- **끝나는 때가 반드시 있다.** 끝이 없는 무료 Plus는 사람이 잊는 순간 영구가 된다.
CREATE TABLE entitlement_grants (
    id          UUID PRIMARY KEY,
    user_id     UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    entitlement VARCHAR(16) NOT NULL CHECK (entitlement IN ('PLUS', 'AD_FREE')),
    starts_at   TIMESTAMPTZ NOT NULL,
    ends_at     TIMESTAMPTZ NOT NULL CHECK (ends_at > starts_at),
    -- 나중에 "이 사람은 왜 Plus인가"에 답할 곳이 이것뿐이다.
    reason      TEXT NOT NULL,
    granted_by  UUID NOT NULL REFERENCES admins(id),
    revoked_at  TIMESTAMPTZ
);

CREATE INDEX idx_entitlement_grants_user ON entitlement_grants (user_id);
