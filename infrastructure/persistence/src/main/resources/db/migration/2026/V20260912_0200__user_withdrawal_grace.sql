-- 탈퇴 유예(30일)와 그 뒤의 정리.
--
-- 탈퇴는 표시(deleted_at)만 남기고 닉네임·소셜 신원을 그대로 둔다. 유예 동안 같은 소셜 계정으로 새로
-- 가입하지 못하게 막고 — 무료 한도가 사용자별로 세어져 탈퇴·재가입으로 되돌릴 수 있었다 — 그 안에 다시
-- 로그인하면 복구한다.
--
-- 유예가 끝나면 익명화 작업이 계정 정보(소셜 신원, 이메일, 닉네임, 연동 계정과 자격증명, 알림·자동화 설정)를
-- 지우고 이 칸에 시각을 남긴다. 일정·메시지 기록은 서비스 분석을 위해 남겼다가 탈퇴 3년 뒤 계정 행과 함께
-- 모두 지운다.
ALTER TABLE users ADD COLUMN anonymized_at TIMESTAMPTZ;

-- 정리 작업이 주기마다 훑는 조건이다. 익명화는 여기에 anonymized_at IS NULL을 더 걸고, 파기는 익명화 여부를
-- 가리지 않는다. 탈퇴한 행만 담아 작게 둔다.
CREATE INDEX idx_users_withdrawn ON users (deleted_at)
    WHERE deleted_at IS NOT NULL;
