-- 메신저 연동을 모임에 붙인다(2026-10-05 연동 모임 서버 설계, 10/05 사용자 결정).
--
-- 연동은 모임장이 모임에 붙이고, 그 방에서 찾은 일정은 모임의 "AI가 찾은 일정"으로 올라온다. user_id는 그대로 두되 뜻이
-- "연동한 사람"이 된다 — 연동은 모임장만 붙이고 모임장이 바뀌면 해제되므로 살아 있는 줄에서는 늘 그 모임의 모임장이다.
--
-- **옛 개인 연동은 옮기지 않고 지운다**(사용자: "현재 데이터 신경 안 써도 됨, 개인 연동 밀어도 상관없음"). 방·구독·받은 메시지·
-- 주기 읽기·메신저 해석 잡은 connection_id CASCADE로 함께 지워진다. 제공자 쪽 웹훅이 남아도 받는 쪽에 고른 방이 없어 버려진다.
-- 그래서 "모임에 붙지 않은 연동" 상태가 없고 team_id는 처음부터 NOT NULL이다.
DELETE FROM integration_connections;

-- 연동마다 고르던 자동화 재정의는 연동 줄의 automation_mode로 옮긴다(값은 옮기지 않는다 — 지울 연동의 것이다).
DROP TABLE automation_connection_overrides;

-- team_id에 외래 키를 걸지 않는다. 모임이 완전 삭제될 때 그 연동은 해제 요청만 적혀 있고, 제공자 쪽 구독 해제·토큰 폐기는 커밋
-- 뒤 작업(IntegrationDisconnectWorker)이 그 줄의 토큰으로 한다. CASCADE면 토큰이 먼저 사라지고, SET NULL은 NOT NULL과 맞지
-- 않는다. 받는 연동 조건이 teams와 조인하므로 모임이 없어진 줄은 그 사이에도 아무것도 받지 않는다.
ALTER TABLE integration_connections
    ADD COLUMN team_id                 UUID        NOT NULL,
    ADD COLUMN automation_mode         VARCHAR(16) NOT NULL DEFAULT 'MANUAL'
        CHECK (automation_mode IN ('AUTOMATIC', 'MANUAL')),
    ADD COLUMN disconnect_requested_at TIMESTAMPTZ NULL,
    ADD COLUMN disconnect_reason       VARCHAR(16) NULL
        CHECK (disconnect_reason IN ('OWNER_CHANGED', 'TEAM_ENDED', 'TEAM_PURGED')),
    ADD CONSTRAINT ck_integration_connections_disconnect
        CHECK ((disconnect_requested_at IS NULL) = (disconnect_reason IS NULL));

-- 한 모임에 같은 계정은 하나(다시 붙이면 토큰만 새로). 다른 모임에는 따로 붙일 수 있다 — 연동 둘이다(규칙 R3). 해제 요청이 적힌
-- 줄은 작업이 지우기 전까지 남으므로 고유에서 뺀다 — 그 사이 새 모임장이 같은 계정을 다시 붙일 수 있어야 한다.
ALTER TABLE integration_connections DROP CONSTRAINT integration_connections_user_provider_account_key;
CREATE UNIQUE INDEX uq_integration_connections_team_account
    ON integration_connections (team_id, provider_key, external_account_id)
    WHERE disconnect_requested_at IS NULL;

CREATE INDEX idx_integration_connections_team ON integration_connections (team_id);
CREATE INDEX idx_integration_connections_disconnect_due
    ON integration_connections (disconnect_requested_at) WHERE disconnect_requested_at IS NOT NULL;
