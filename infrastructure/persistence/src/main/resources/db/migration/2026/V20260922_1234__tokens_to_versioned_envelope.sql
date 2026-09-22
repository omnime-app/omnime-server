-- 연동 토큰·구독 비밀·캘린더 비밀번호를 **번호 붙은 봉투**로 옮긴다.
--
-- 이 값들은 이미 AES-256-GCM으로 잠겨 있었다. 바꾸는 것은 **보관하는 모양**이다:
--
--   전  값 BYTEA + iv BYTEA (칸 둘)         ← 열쇠 번호가 없다
--   후  BYTEA 하나 [형식1B][번호1B][iv12B][암호문‖태그]
--
-- **번호가 없으면 열쇠를 갈 수 없다.** 어느 행이 옛 열쇠로 잠겼는지 알 방법이 없어 전부 한 번에
-- 갈아야 하고, 도중에 죽으면 반은 옛 열쇠 반은 새 열쇠인데 구분이 안 된다. 열쇠가 샌 날 그것을
-- 알게 되는 것은 최악의 시점이다.
--
-- **옮기지 않고 버린다.** 옛 값은 INTEGRATION_ENCRYPTION_KEY로 잠겨 있고 새 값은 OMNIME_DATA_KEY로
-- 잠근다 — SQL은 어느 쪽도 풀지 못하므로 마이그레이션으로 옮길 수가 없다. 앱에서 옮기는 길도 있지만,
-- **지금 연동한 사용자가 없다**(2026-09-22 확인). 쓰지 않는 코드를 한 벌 더 두는 값이 더 비싸다.
--
-- 남아 있는 행이 있다면 그 연동은 **다시 연결해야 한다.** 토큰이 사라질 뿐 행은 남으므로,
-- 사용자에게는 "다시 연결하기"가 뜨는 상태다 — 탈퇴 유예 중인 연동이 이미 그 상태로 남는다.
ALTER TABLE integration_connections
    DROP COLUMN access_token,
    DROP COLUMN access_token_iv,
    DROP COLUMN refresh_token,
    DROP COLUMN refresh_token_iv,
    ADD COLUMN access_token_enc  BYTEA,
    ADD COLUMN refresh_token_enc BYTEA;

ALTER TABLE integration_message_subscriptions
    DROP COLUMN secret,
    DROP COLUMN secret_iv,
    ADD COLUMN secret_enc BYTEA;

ALTER TABLE calendar_import_accounts
    DROP COLUMN password,
    DROP COLUMN password_iv,
    ADD COLUMN password_enc BYTEA;

COMMENT ON COLUMN integration_connections.access_token_enc IS
    '앱에서 AES-256-GCM으로 잠근 토큰. 열쇠 번호는 두 번째 바이트 — get_byte(access_token_enc, 1)';
