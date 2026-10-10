-- 탈퇴 사유(기획 2026-10-10). 탈퇴할 때 앱이 고른 사유 하나와, "기타"일 때만 적은 글을 남겨 운영 콘솔이 읽는다. 탈퇴 한 번이 한 줄이다.
-- 사유 없이 탈퇴하면(본문 없는 DELETE /v1/me — 1.11.0 앱) 줄을 만들지 않는다.
--
-- 줄은 계정이 지워져도 남는다. 유예가 끝나 익명화될 때 user_id만 비우고(JdbcWithdrawnUserAnonymizer), 보관 기간이 끝나 users 행이
-- 지워질 때도 외래 키가 user_id만 비운다(ON DELETE SET NULL). 사유·글·가입 후 일수·탈퇴 시각은 사람과 이어지지 않은 채 추이로 남는다.
--
-- 유예 안에 복구하면 restored_at을 채운다. 줄은 지우지 않는다 — "떠나려다 돌아온 사람"도 사유를 읽을 거리다.
CREATE TABLE withdrawal_feedback (
    id                UUID        PRIMARY KEY,
    user_id           UUID        REFERENCES users (id) ON DELETE SET NULL,
    reason            VARCHAR(32) NOT NULL
        CHECK (reason IN ('NOT_USING', 'INCONVENIENT', 'MISSING_FEATURE', 'SWITCHING_APP', 'OTHER')),
    -- 앞뒤 공백을 걷은 200자까지. 사유가 OTHER일 때만 채운다.
    detail            TEXT        CHECK (detail IS NULL OR reason = 'OTHER'),
    -- 가입(users.created_at)부터 탈퇴까지 꽉 찬 날 수.
    days_since_signup INT         NOT NULL CHECK (days_since_signup >= 0),
    withdrawn_at      TIMESTAMPTZ NOT NULL,
    restored_at       TIMESTAMPTZ
);

-- 운영 콘솔의 기간 조회와 새것부터 넘기기.
CREATE INDEX idx_withdrawal_feedback_withdrawn ON withdrawal_feedback (withdrawn_at DESC, id DESC);
-- 복구·익명화·회원 상세가 그 사람의 줄을 찾는다.
CREATE INDEX idx_withdrawal_feedback_user ON withdrawal_feedback (user_id) WHERE user_id IS NOT NULL;
