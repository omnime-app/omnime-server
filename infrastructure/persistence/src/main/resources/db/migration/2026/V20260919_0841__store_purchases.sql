-- App Store에서 받은 거래. **행 하나가 결제 한 번이다** — 구독은 갱신마다 행이 는다.
--
-- 누가 무엇을 쓸 수 있는지(요금제·광고 제거)는 여기서만 정한다. 앱이 "샀다"고 말하는 것만으로는 권한이
-- 생기지 않고, 서버가 Apple 서명을 검증해 이 표에 남긴 것만 센다.
CREATE TABLE store_purchases (
    id                      UUID PRIMARY KEY,
    user_id                 UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    -- 같은 거래는 여러 번 온다(앱 재전송·복원·Apple 알림). 한 번만 반영하는 유일 키다.
    transaction_id          TEXT NOT NULL UNIQUE,
    -- 구독 하나를 묶는다. 갱신해도 그대로다. 다른 계정으로 옮겨 가는 것을 막을 때 이것으로 주인을 찾는다.
    original_transaction_id TEXT NOT NULL,
    product_id              TEXT NOT NULL,
    -- 무엇을 켜는지. 상품 ID가 바뀌어도(월간·연간) 켜지는 것은 이 둘뿐이다.
    entitlement             VARCHAR(16) NOT NULL CHECK (entitlement IN ('PLUS', 'AD_FREE')),
    -- TestFlight 구매는 샌드박스인데 운영 서버로 온다. 권한은 켜되 가를 수 있게 남긴다.
    environment             VARCHAR(16) NOT NULL CHECK (environment IN ('PRODUCTION', 'SANDBOX')),
    purchased_at            TIMESTAMPTZ NOT NULL,
    -- 구독이 끝나는 시각. 1회 구매(광고 제거)는 없다.
    expires_at              TIMESTAMPTZ,
    -- Apple이 환불 등으로 거둔 시각. 같은 거래가 다시 오면서 채워진다.
    revoked_at              TIMESTAMPTZ,
    free_trial              BOOLEAN NOT NULL DEFAULT FALSE,
    -- Apple이 이 내용에 서명한 시각. 알림은 순서를 보장하지 않아, 더 옛날 소식이 새 상태를 덮지 않게 한다.
    signed_at               TIMESTAMPTZ,
    recorded_at             TIMESTAMPTZ NOT NULL,
    updated_at              TIMESTAMPTZ NOT NULL
);

-- 요금제를 정할 때마다 그 사람의 거래를 전부 읽는다. 한 사람의 거래는 많아야 갱신 횟수만큼이다.
CREATE INDEX idx_store_purchases_user ON store_purchases (user_id);
CREATE INDEX idx_store_purchases_original ON store_purchases (original_transaction_id);
