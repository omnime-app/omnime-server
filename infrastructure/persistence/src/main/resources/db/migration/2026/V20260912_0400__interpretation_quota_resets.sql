-- 관리자가 회원의 이번 달 AI 일정 변환 사용량을 초기화한 기록.
--
-- 잡 행을 지우지 않는다. 잡은 과금 이력이자 품질 지표의 원천이라, 지우면 초기화와 함께 그 둘이
-- 사라진다. 대신 "이 시각부터 다시 센다"를 남기고, 한도 구간의 시작을 그 시각으로 당긴다.
CREATE TABLE interpretation_quota_resets (
    id        UUID PRIMARY KEY,
    user_id   UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    -- 누가 풀어 줬는지는 감사 로그에도 남지만, 이 행만 보고도 답할 수 있게 둔다.
    admin_id  UUID NOT NULL REFERENCES admins(id),
    reset_at  TIMESTAMPTZ NOT NULL
);

-- 한도를 셀 때마다 그 사용자의 가장 최근 초기화를 읽는다.
CREATE INDEX idx_interpretation_quota_resets_user ON interpretation_quota_resets (user_id, reset_at DESC);
