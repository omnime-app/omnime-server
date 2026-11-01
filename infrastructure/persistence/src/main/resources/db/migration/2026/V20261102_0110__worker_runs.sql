-- 워커가 마지막으로 언제 돌았고 어땠나(관리 콘솔 운영 상태판의 워커 표, 콘솔 리뉴얼 5-2).
--
-- 지금 표는 워커 이름마다 최신 한 줄만 든다(upsert). 회차가 끝날 때 한 번, 상주 워커는 30초마다 한 번 덮어쓴다 — 회차를 쌓지 않으므로
-- 크기는 워커 수(서른 남짓)에서 늘지 않는다. 실패만 옆 표(worker_run_failures)에 쌓고 7일이 지나면 지운다.
--
-- error_summary는 예외 클래스 이름과 고정된 짧은 글뿐이다. 예외 메시지는 사용자 글·주소·id를 품을 수 있어 싣지 않는다.
CREATE TABLE worker_runs (
    worker_name      TEXT        PRIMARY KEY,
    kind             TEXT        NOT NULL CHECK (kind IN ('SCHEDULED', 'RESIDENT')),
    -- 정기 작업: 마지막 회차의 시작·끝. 상주 워커: 이 프로세스에서 루프를 처음 올린 때(끝은 비어 있다).
    started_at       TIMESTAMPTZ,
    finished_at      TIMESTAMPTZ,
    outcome          TEXT        CHECK (outcome IN ('OK', 'FAILED', 'SKIPPED_LOCK')),
    processed        INTEGER,
    error_summary    TEXT,
    -- 상주 워커만: 루프가 마지막으로 돈 때(30초마다 덮어쓴다), 이 프로세스에서 다시 올린 횟수.
    heartbeat_at     TIMESTAMPTZ,
    restart_count    INTEGER     NOT NULL DEFAULT 0,
    -- 상시 연결(메신저 Gateway)만: 연결 상태와 마지막 READY·RESUMED.
    connection_state TEXT,
    last_ready_at    TIMESTAMPTZ,
    last_resumed_at  TIMESTAMPTZ,
    updated_at       TIMESTAMPTZ NOT NULL
);

-- 최근 실패만(7일). 지금 표는 최신 한 줄이라 실패 뒤에 성공하면 실패가 덮인다 — 그 사이를 여기서 본다.
CREATE TABLE worker_run_failures (
    id            BIGSERIAL   PRIMARY KEY,
    worker_name   TEXT        NOT NULL,
    started_at    TIMESTAMPTZ NOT NULL,
    finished_at   TIMESTAMPTZ NOT NULL,
    error_summary TEXT        NOT NULL
);

CREATE INDEX idx_worker_run_failures_worker_finished ON worker_run_failures (worker_name, finished_at DESC);
CREATE INDEX idx_worker_run_failures_finished ON worker_run_failures (finished_at);
