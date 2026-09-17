-- 내부 시험 계정 표시. 지표에서 빼고 볼 수 있게 한다. 지금은 운영자가 SQL로 켠다 — 켜고 끄는 화면은
-- 그것을 쓰는 일이 실제로 생길 때 감사 로그와 함께 만든다.
ALTER TABLE users ADD COLUMN is_test BOOLEAN NOT NULL DEFAULT FALSE;

-- 같은 세션 퍼널은 세션 안에서 사용자의 이벤트를 시간순으로 잇는다.
CREATE INDEX idx_analytics_events_session_occurred
    ON analytics_events(session_id, occurred_at)
    WHERE session_id IS NOT NULL;
