-- 근무표 계산(설계: 근무표 서버 설계 2026-10-30, PR 4 "계산기 · 대안 고르기"). 계산 한 번과 그 대안 두 표를 더한다.
--
-- roster_solve_runs   계산 한 번. QUEUED 줄이 곧 아웃박스다 — 근무표를 바꾸는 트랜잭션과 같은 커밋에 들어가고, 커밋 뒤 Redis 대기열에
--                     id만 싣는다. 워커는 QUEUED일 때만 RUNNING으로 바꿔 집고(한 대만 이긴다) 풀이기가 도는 동안 lease_until을 늘린다.
--                     스윕이 오래 대기인 줄을 다시 싣고, lease가 지난 RUNNING을 되살린다. 새 계산(대안 다섯·빈 칸만 채우기)은 앞의 대기·
--                     실행 중인 계산을 CANCELLED로 덮는다. 계산 중(SOLVING)은 근무표 상태가 아니라 이 줄이 든다.
-- roster_candidates   대안 하나 — 칸은 jsonb 한 덩어리({userId, date, shiftId, positionId} 목록). 고르면 다듬기 revision의 칸으로 펼친다.
--                     고르지 않은 대안은 근무표를 게시하면 지운다(S6, 계산 중간물). 빈 칸만 채우기를 적용하면 앞 칸(previous_assignments)을
--                     적어 한 번 되돌릴 수 있다.
--
-- 근무표를 완전히 지우면(모임째) 함께 지워진다. 근무표 지움 표시(soft delete)는 이 줄을 건드리지 않는다.
CREATE TABLE roster_solve_runs (
    id                 UUID        PRIMARY KEY,
    roster_id          UUID        NOT NULL REFERENCES rosters (id) ON DELETE CASCADE,
    kind               VARCHAR(16) NOT NULL CHECK (kind IN ('FULL', 'FILL', 'WHAT_IF')),
    status             VARCHAR(16) NOT NULL CHECK (status IN ('QUEUED', 'RUNNING', 'DONE', 'FAILED', 'CANCELLED')),
    outcome            VARCHAR(24) CHECK (outcome IN ('FOUND', 'PROVEN_IMPOSSIBLE', 'TIMED_OUT', 'SHORTAGE')),
    triggered_by       VARCHAR(24) NOT NULL CHECK (triggered_by IN ('OWNER', 'REQUESTS_CLOSED')),
    -- 시작한 모임장. 신청 마감이 저절로 실은 계산은 비어 있다. FK를 두지 않는다 — 탈퇴해도 계산 기록은 남는다.
    requested_by       UUID,
    -- 선택: 직접 고친 칸 남기기 · 부족한 칸 비워 두기 · 이 계산에서만 풀어 볼 조건(WHAT_IF·대안 다섯) · seed · 대안 하나당 시간 상한(초, 서버가 1~60으로 막는다).
    keep_manual        BOOLEAN     NOT NULL,
    allow_short_cells  BOOLEAN     NOT NULL,
    relax_type         VARCHAR(32),
    relax_value        INT,
    seed_offset        INT         NOT NULL CHECK (seed_offset >= 0),
    time_limit_seconds INT         NOT NULL CHECK (time_limit_seconds BETWEEN 1 AND 600),
    -- 문제의 지문. 같은 근무표·종류·지문·seed의 끝난 계산이 있으면 다시 풀지 않고 결과를 옮긴다.
    input_hash         VARCHAR(64),
    -- 빈 칸만 채우기가 계산한 다듬기의 지문 — 적용할 때 그사이 다듬기가 바뀌었는지 본다.
    draft_hash         VARCHAR(64),
    -- 답이 없음을 증명했을 때 부딪힌 조건({conditions: [{type, value, label}], summary}) · 신청 때문에 생긴 부족 칸 목록.
    conflict           JSONB,
    shortages          JSONB,
    -- WHAT_IF의 답. 시간 안에 못 가렸으면 비어 있다.
    feasible           BOOLEAN,
    elapsed_ms         BIGINT,
    -- 실패했을 때 화면에 보일 말. 원인은 로그에만 남긴다.
    failure            TEXT,
    attempts           INT         NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    lease_until        TIMESTAMPTZ,
    created_at         TIMESTAMPTZ NOT NULL,
    queued_at          TIMESTAMPTZ NOT NULL,
    started_at         TIMESTAMPTZ,
    finished_at        TIMESTAMPTZ,
    -- 조건 하나를 푼 계산: WHAT_IF는 반드시, 대안 다섯은 골라서("만들 수 있어요" 뒤 그 조건으로), 빈 칸만 채우기는 없다.
    CONSTRAINT ck_roster_solve_runs_relax CHECK ((kind <> 'WHAT_IF' OR relax_type IS NOT NULL) AND (kind <> 'FILL' OR relax_type IS NULL))
);

-- 근무표의 가장 최근 계산(카드·다듬기), 다시 쓸 결과 찾기.
CREATE INDEX idx_roster_solve_runs_roster ON roster_solve_runs (roster_id, created_at DESC, id DESC);
-- 스윕 — 오래 대기인 줄, lease가 지난 RUNNING.
CREATE INDEX idx_roster_solve_runs_active ON roster_solve_runs (status, queued_at) WHERE status IN ('QUEUED', 'RUNNING');

CREATE TABLE roster_candidates (
    id                   UUID        PRIMARY KEY,
    run_id               UUID        NOT NULL REFERENCES roster_solve_runs (id) ON DELETE CASCADE,
    roster_id            UUID        NOT NULL REFERENCES rosters (id) ON DELETE CASCADE,
    -- 계산 안의 차례(1부터). 1번이 "다른 대안과 다른 칸" 테두리의 기준이다.
    rank                 SMALLINT    NOT NULL CHECK (rank >= 1),
    -- 성격. 빈 칸만 채우기·조건에 가장 부합한 근무표는 비어 있다.
    candidate_character  VARCHAR(24) CHECK (candidate_character IN ('BALANCED', 'MOST_REQUESTS', 'EVEN_COUNTS', 'EVEN_WEEKENDS', 'SHORT_RUNS')),
    -- 숫자: 신청 반영 % · 근무 수 차이 · 주말 근무 차이 · 최대 연속 · 어긴 칸.
    scores               JSONB       NOT NULL,
    assignments          JSONB       NOT NULL,
    created_at           TIMESTAMPTZ NOT NULL,
    chosen_at            TIMESTAMPTZ,
    applied_at           TIMESTAMPTZ,
    previous_assignments JSONB,
    applied_hash         VARCHAR(64),
    undone_at            TIMESTAMPTZ,
    CONSTRAINT uq_roster_candidates_rank UNIQUE (run_id, rank)
);

-- 게시할 때 고르지 않은 대안을 지운다.
CREATE INDEX idx_roster_candidates_roster ON roster_candidates (roster_id);
