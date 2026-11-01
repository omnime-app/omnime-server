-- 운영 상태판의 추세(관리 콘솔 개편 5-1). 수집기가 주기(기본 30초)마다 한 장 만든 스냅샷의 납작한 값(이름 → 정수)을 한 줄씩 쌓는다. 추세는 큐 표를
-- 기간으로 다시 훑지 않고 여기서만 그린다. 7일이 지난 줄은 수집기가 같은 회차에 지운다 — 표는 많아야 2만 줄쯤이다(30초 주기).
--
-- gauges에는 개수와 "가장 오래 기다린 초"만 든다. 회원·방·글은 없다.
CREATE TABLE ops_snapshots (
    captured_at TIMESTAMPTZ NOT NULL PRIMARY KEY,
    gauges      JSONB       NOT NULL
);

-- 확인 카드(Omni)의 기다리는 수. 있던 색인(user_id, status, created_at)은 회원이 앞이라 전체 개수를 세려면 색인을 통째로 훑는다.
-- 아직 끝나지 않은 줄만 드는 부분 색인이라 끝난 카드가 쌓여도 커지지 않는다.
CREATE INDEX idx_ai_pending_actions_open ON ai_pending_actions (created_at) WHERE status IN ('PENDING', 'RUNNING');
