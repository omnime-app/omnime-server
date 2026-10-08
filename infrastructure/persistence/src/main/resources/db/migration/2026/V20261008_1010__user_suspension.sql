-- 사용자 정지(소셜 네트워크 심사 대비, 기획 2026-10-08). 운영자가 신고를 처리하며 정지하면 그 사람의 모든 요청이 403
-- ACCOUNT_SUSPENDED로 막히고 푸시도 가지 않는다. 쓴 글·일정은 지우지 않는다.
--
-- suspended_until이 비어 있으면 풀 때까지 정지다. 시각이 지나면 따로 풀지 않아도 막지 않는다(판정이 지금 시각과 견준다).
-- 정지를 풀면 세 칸을 모두 비운다 — 언제 누가 정지·해제했는지는 운영 기록(admin_audit_logs)에 남는다.
ALTER TABLE users
    ADD COLUMN suspended_at      TIMESTAMPTZ,
    ADD COLUMN suspended_until   TIMESTAMPTZ,
    -- 운영자가 적은 까닭. 사용자에게 보이지 않는다.
    ADD COLUMN suspension_reason VARCHAR(500),
    ADD CONSTRAINT ck_users_suspension CHECK (
        suspended_at IS NOT NULL OR (suspended_until IS NULL AND suspension_reason IS NULL)),
    ADD CONSTRAINT ck_users_suspension_until CHECK (suspended_until IS NULL OR suspended_until > suspended_at);
