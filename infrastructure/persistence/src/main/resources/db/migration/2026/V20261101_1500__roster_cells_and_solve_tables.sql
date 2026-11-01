-- 재설계 PR-B: 근무표 배정을 게시본·다듬기로 나누고 계산 결과 JSON을 표로(설계: 모임·근무표·일정 재설계 2026-11-01 5-2·5-3·5-4·12절 ②·13절).
--
-- roster_cells          게시본. 지금 게시본 칸(retired_at 없음)과 게시본에서 빠졌지만 일정이 남는 칸(retired_at 있음 — 지난날의 바뀐 칸,
--                       근무표를 떠난 멤버의 이미 시작한 근무, 지워진 일정을 가리키던 칸). 다시 게시하면 그대로인 칸은 줄을 고치고(id·
--                       schedule_id 유지), 새 칸은 넣고, 빠진 칸은 retired로 남긴다. 일정 하나는 칸 하나가 가리킨다(schedule_id UNIQUE,
--                       retired 포함) — 일정 → 근무 표시가 이 한 줄을 읽는다(지금은 차수마다 복사한 줄 중 최신을 DISTINCT ON으로 골랐다).
-- roster_draft_cells    다듬기(모임장이 고치는 작업물). 바뀐 칸 표시(swap_id)를 함께 든다 — 다시 게시해도 테두리가 남는다.
-- rosters.draft_version 다듬기가 바뀔 때마다 +1. 빈 칸만 채우기의 "그사이 다듬기가 바뀌었나"를 지문(draft_hash·applied_hash) 대신 이 번호로 본다
--                       (설계 8절 — 고쳤다 똑같이 되돌려도 "바뀜"). published_revision은 번호만 남는다(알림 열쇠·바꾸기 applied_revision).
-- roster_candidate_cells · roster_draft_undo_cells · roster_solve_shortages(+ _users)
--                       roster_candidates.assignments·previous_assignments, roster_solve_runs.shortages JSON의 칸. 배열 차례는 sort_order가 지킨다.
--                       근무·포지션·사람은 외래 키로 건다. 같은 근무표의 근무인지는 부모(계산)를 거쳐 점검 조회문이 본다
--                       (roster_shift_and_position_ids_known) — 부모 줄의 roster_id 복사를 지우기 때문이다(roster_candidates·roster_swap_cells).
--                       근무·포지션 외래 키는 CASCADE다: 근무표 시간대·포지션은 근무표와 함께만 사라지고(모임 완전 삭제 → 근무표 CASCADE), 그때
--                       부모(계산·바꾸기)를 거쳐 오는 CASCADE보다 시간대 쪽 검사가 먼저 돌아 NO ACTION이면 지우기가 막힌다.
-- roster_swap_cells     is_open(요청 상태의 복사)·roster_id(부모의 복사) 지움. "열린 요청은 칸마다 하나"는 근무표 잠금 안에서 코드가 본다
--                       (RequestRosterSwap의 SHIFT_BUSY) + 점검 ⑦.
-- roster_request_days   최신만 — 다시 보낸 앞 줄(deleted_at)은 지운다(읽는 기능 없음).
-- roster_swaps          요청한 사람·상대의 외래 키 CASCADE → SET NULL(계정 파기 때 기록을 남긴다). 그래서 상대 필수 CHECK는 지운다.
-- rosters               status와 published_revision을 CHECK로 묶는다(PUBLISHED ⇔ published_revision > 0).
--
-- 옮기기: 게시본 = revision = published_revision 줄, 다듬기 = published_revision + 1 줄(swap_id 포함). schedule_id를 가진 줄은 차수와
-- 상관없이 일정마다 최신 한 줄을 살려 게시본에 없으면 retired 칸으로. 미게시 근무표는 다듬기만. 지운 근무표도 옮긴다.
-- 멈춤: 읽던 모양과 다른 줄·JSON, 한 일정을 두 칸이 가리킴, 수가 어긋남 — 예외로 멈춘다(이 파일 전체가 한 트랜잭션이라 아무것도 바뀌지 않는다).
-- 그대로 두는 것: schedules.roster_id(PR-C), roster_members.left_at·left_reason(PR-D — TEAM_LEFT를 team_members에서 읽으려면 그쪽 지움 표시가 먼저),
--                 first_published_revision(처음 들어온 멤버 알림), input_hash(계산 입력의 지문).

-- ============================================================ 0. 옮기기 전 확인
DO $$
DECLARE
    bad TEXT;
BEGIN
    SELECT string_agg(id || ' ' || status || ' ' || published_revision, ', ') INTO bad
      FROM rosters WHERE (status = 'PUBLISHED') <> (published_revision > 0);
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'roster status and published revision disagree: %', bad;
    END IF;

    -- 다듬기보다 뒤 차수의 줄은 지금 코드가 만들지 않는다(게시가 비운다). 있으면 어디에 둘지 정해야 한다.
    SELECT string_agg(DISTINCT a.roster_id || ' rev ' || a.revision, ', ') INTO bad
      FROM roster_assignments a JOIN rosters r ON r.id = a.roster_id WHERE a.revision > r.published_revision + 1;
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'roster assignments beyond the draft revision: %', bad;
    END IF;

    -- 다듬기 줄은 일정을 잇지 않는다.
    SELECT string_agg(a.id::text, ', ') INTO bad
      FROM roster_assignments a JOIN rosters r ON r.id = a.roster_id
     WHERE a.revision = r.published_revision + 1 AND a.schedule_id IS NOT NULL;
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'draft roster assignments link a schedule: %', bad;
    END IF;

    -- 일정 하나는 한 근무표의 칸이 가리키고, 게시본 안에서는 한 칸만 가리킨다.
    SELECT string_agg(schedule_id::text, ', ') INTO bad
      FROM (SELECT schedule_id FROM roster_assignments WHERE schedule_id IS NOT NULL
             GROUP BY schedule_id HAVING COUNT(DISTINCT roster_id) > 1) x;
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'schedules linked from two rosters: %', bad;
    END IF;
    SELECT string_agg(schedule_id::text, ', ') INTO bad
      FROM (SELECT a.schedule_id FROM roster_assignments a JOIN rosters r ON r.id = a.roster_id
             WHERE a.schedule_id IS NOT NULL AND a.revision = r.published_revision
             GROUP BY a.schedule_id HAVING COUNT(*) > 1) x;
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'schedules linked from two cells of one published revision: %', bad;
    END IF;

    -- 되돌리기 사진은 적용했을 때만 있다(markApplied가 함께 적는다) — 표로 옮기면 "적용함"이 사진이 있다는 뜻이 된다.
    SELECT string_agg(id::text, ', ') INTO bad
      FROM roster_candidates WHERE (applied_at IS NULL) <> (previous_assignments IS NULL);
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'candidates whose undo snapshot and applied time disagree: %', bad;
    END IF;

    -- JSON 모양(JdbcRosterSolveRuns의 문서 record): 배열이고, 칸마다 읽던 열쇠가 있다.
    SELECT string_agg(DISTINCT x.source || ' ' || x.id, ', ') INTO bad FROM (
        SELECT 'candidates' AS source, d.id FROM roster_candidates d WHERE jsonb_typeof(d.assignments) <> 'array'
        UNION ALL
        SELECT 'candidates', d.id FROM roster_candidates d, jsonb_array_elements(d.assignments) c
         WHERE jsonb_typeof(d.assignments) = 'array'
           AND (c ->> 'userId' IS NULL OR c ->> 'date' IS NULL OR c ->> 'shiftId' IS NULL)
        UNION ALL
        SELECT 'undo', d.id FROM roster_candidates d
         WHERE d.previous_assignments IS NOT NULL AND jsonb_typeof(d.previous_assignments) <> 'array'
        UNION ALL
        SELECT 'undo', d.id FROM roster_candidates d, jsonb_array_elements(d.previous_assignments) c
         WHERE jsonb_typeof(d.previous_assignments) = 'array'
           AND (c ->> 'userId' IS NULL OR c ->> 'date' IS NULL OR c ->> 'shiftId' IS NULL OR c ->> 'origin' IS NULL
                OR jsonb_typeof(c -> 'waived') IS DISTINCT FROM 'boolean' OR jsonb_typeof(c -> 'forced') IS DISTINCT FROM 'boolean')
        UNION ALL
        SELECT 'shortages', s.id FROM roster_solve_runs s
         WHERE s.shortages IS NOT NULL AND jsonb_typeof(s.shortages) NOT IN ('array', 'null')
        UNION ALL
        SELECT 'shortages', s.id FROM roster_solve_runs s, jsonb_array_elements(s.shortages) c
         WHERE jsonb_typeof(s.shortages) = 'array'
           AND (c ->> 'date' IS NULL OR c ->> 'shiftId' IS NULL OR jsonb_typeof(c -> 'needed') IS DISTINCT FROM 'number'
                OR jsonb_typeof(c -> 'available') IS DISTINCT FROM 'number'
                OR jsonb_typeof(c -> 'unavailableUserIds') IS DISTINCT FROM 'array')) x;
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'roster solve JSON has an unexpected shape: %', bad;
    END IF;

    -- JSON 안의 근무·포지션은 부모 근무표의 것(PR-A가 UUID 글로 바꿨다), 사람은 있는 회원이다 — 외래 키로 걸 수 있어야 한다.
    WITH cells AS (
        SELECT 'candidates' AS source, s.roster_id, c FROM roster_candidates d JOIN roster_solve_runs s ON s.id = d.run_id,
               jsonb_array_elements(d.assignments) c
        UNION ALL
        SELECT 'undo', s.roster_id, c FROM roster_candidates d JOIN roster_solve_runs s ON s.id = d.run_id,
               jsonb_array_elements(d.previous_assignments) c WHERE jsonb_typeof(d.previous_assignments) = 'array'
        UNION ALL
        SELECT 'shortages', s.roster_id, c FROM roster_solve_runs s, jsonb_array_elements(s.shortages) c
         WHERE jsonb_typeof(s.shortages) = 'array'),
         users_in AS (
        SELECT source, c ->> 'userId' AS user_id FROM cells WHERE source <> 'shortages'
        UNION ALL
        SELECT 'shortages', u FROM cells, jsonb_array_elements_text(c -> 'unavailableUserIds') u WHERE source = 'shortages')
    SELECT string_agg(DISTINCT x, '; ') INTO bad FROM (
        SELECT u.source || ' ' || u.roster_id || ' ' || (u.c ->> 'shiftId') || '/' || COALESCE(u.c ->> 'positionId', '-') AS x
          FROM cells u
         WHERE NOT EXISTS (SELECT 1 FROM shift_types st WHERE st.roster_id = u.roster_id AND st.id::text = u.c ->> 'shiftId')
            OR (u.c ->> 'positionId' IS NOT NULL
                AND NOT EXISTS (SELECT 1 FROM roster_positions p WHERE p.roster_id = u.roster_id AND p.id::text = u.c ->> 'positionId'))
        UNION ALL
        SELECT source || ' user ' || user_id FROM users_in
         WHERE NOT EXISTS (SELECT 1 FROM users w WHERE w.id::text = users_in.user_id)) y;
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'roster solve JSON points to shifts, positions or users it cannot keep: %', bad;
    END IF;

    SELECT string_agg(c.swap_id || ' ' || c.side, ', ') INTO bad
      FROM roster_swap_cells c JOIN roster_swaps w ON w.id = c.swap_id WHERE c.roster_id <> w.roster_id;
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'swap cells whose roster differs from their swap: %', bad;
    END IF;
END $$;

-- 옮기기 전 수 — 근무표마다 게시본 칸·다듬기 칸·이은 일정(DISTINCT)·게시본 밖 일정·바뀐 칸 표시(게시본/다듬기). 끝에서 줄마다 맞댄다.
CREATE TEMPORARY TABLE redesign_b_roster_counts AS
SELECT r.id AS roster_id,
       (SELECT COUNT(*) FROM roster_assignments a WHERE a.roster_id = r.id AND r.published_revision > 0
                                                    AND a.revision = r.published_revision) AS published,
       (SELECT COUNT(*) FROM roster_assignments a WHERE a.roster_id = r.id AND a.revision = r.published_revision + 1) AS draft,
       (SELECT COUNT(DISTINCT a.schedule_id) FROM roster_assignments a WHERE a.roster_id = r.id) AS schedules,
       (SELECT COUNT(DISTINCT a.schedule_id) FROM roster_assignments a
         WHERE a.roster_id = r.id AND a.schedule_id IS NOT NULL
           AND NOT EXISTS (SELECT 1 FROM roster_assignments p WHERE p.roster_id = r.id AND p.schedule_id = a.schedule_id
                                                              AND p.revision = r.published_revision)) AS retired,
       (SELECT COUNT(*) FROM roster_assignments a WHERE a.roster_id = r.id AND r.published_revision > 0
                                                    AND a.revision = r.published_revision AND a.swap_id IS NOT NULL) AS published_swaps,
       (SELECT COUNT(*) FROM roster_assignments a WHERE a.roster_id = r.id AND a.revision = r.published_revision + 1
                                                    AND a.swap_id IS NOT NULL) AS draft_swaps
  FROM rosters r;

CREATE TEMPORARY TABLE redesign_b_counts (what TEXT PRIMARY KEY, before BIGINT NOT NULL);
INSERT INTO redesign_b_counts (what, before)
SELECT 'candidate cells', COALESCE(SUM(jsonb_array_length(assignments)), 0) FROM roster_candidates
UNION ALL SELECT 'undo snapshots', COUNT(*) FROM roster_candidates WHERE previous_assignments IS NOT NULL
UNION ALL SELECT 'undo cells', COALESCE(SUM(jsonb_array_length(previous_assignments)), 0)
            FROM roster_candidates WHERE jsonb_typeof(previous_assignments) = 'array'
UNION ALL SELECT 'shortages', COALESCE(SUM(jsonb_array_length(shortages)), 0)
            FROM roster_solve_runs WHERE jsonb_typeof(shortages) = 'array'
UNION ALL SELECT 'shortage users', COUNT(*)
            FROM roster_solve_runs s, jsonb_array_elements(s.shortages) c, jsonb_array_elements_text(c -> 'unavailableUserIds') u
           WHERE jsonb_typeof(s.shortages) = 'array'
UNION ALL SELECT 'swap cells', COUNT(*) FROM roster_swap_cells
UNION ALL SELECT 'request days kept', COUNT(*) FROM roster_request_days WHERE deleted_at IS NULL
UNION ALL SELECT 'swaps', COUNT(*) FROM roster_swaps;

-- 다듬기의 지문 — SolveProblems.fingerprint(QueueRosterSolve.workingCells)와 같은 글을 같은 차례로 만든다: 지금 근무할 멤버(떠나지 않은)의
-- 다듬기 칸을 날짜 → 사람(Java UUID.compareTo: 앞 64비트, 뒤 64비트를 부호 있는 수로) → 근무 열쇠(글자 코드 차례) 차례로,
-- 칸마다 "사람 날짜 근무 포지션 출처 허용 무시\n"을 이어 SHA-256(소문자 16진). 계산·대안의 지문이 지금 다듬기와 같으면 번호 0(옮긴 뒤
-- 다듬기 번호)을 주고, 다르면 비운다 — 다르면 지금 코드도 "바뀜"으로 막는다(DRAFT_CHANGED·FILL_NOT_UNDOABLE). 이 글 모양을 시험이 Java와 맞댄다.
CREATE FUNCTION pg_temp.redesign_b_draft_fingerprint(target UUID) RETURNS TEXT LANGUAGE sql STABLE AS $$
    SELECT encode(sha256(convert_to(COALESCE(string_agg(x.line, '' ORDER BY x.work_date, x.user_high, x.user_low, x.shift_key), ''),
                                    'UTF8')), 'hex')
      FROM (SELECT a.user_id::text || to_char(a.work_date, 'YYYY-MM-DD') || st.rule_id || COALESCE(rp.rule_id, '') || a.origin
                       || CASE WHEN a.waived THEN 'true' ELSE 'false' END || CASE WHEN a.forced THEN 'true' ELSE 'false' END
                       || chr(10) AS line,
                   a.work_date,
                   ('x' || substr(replace(a.user_id::text, '-', ''), 1, 16))::bit(64)::bigint AS user_high,
                   ('x' || substr(replace(a.user_id::text, '-', ''), 17, 16))::bit(64)::bigint AS user_low,
                   st.rule_id COLLATE "C" AS shift_key
              FROM roster_assignments a
              JOIN rosters r ON r.id = a.roster_id AND a.revision = r.published_revision + 1
              JOIN roster_members m ON m.roster_id = a.roster_id AND m.user_id = a.user_id AND m.left_at IS NULL
              JOIN shift_types st ON st.id = a.shift_type_id
              LEFT JOIN roster_positions rp ON rp.id = a.position_id
             WHERE a.roster_id = target) x
$$;

-- ============================================================ 1. 근무표 칸: 게시본·다듬기
ALTER TABLE rosters ADD COLUMN draft_version INT NOT NULL DEFAULT 0 CONSTRAINT ck_rosters_draft_version CHECK (draft_version >= 0);
ALTER TABLE rosters ADD CONSTRAINT ck_rosters_published CHECK ((status = 'PUBLISHED') = (published_revision > 0));

CREATE TABLE roster_cells (
    id            UUID PRIMARY KEY,
    roster_id     UUID        NOT NULL REFERENCES rosters (id) ON DELETE CASCADE,
    user_id       UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    work_date     DATE        NOT NULL,
    shift_type_id UUID        NOT NULL,
    position_id   UUID,
    origin        VARCHAR(16) NOT NULL CONSTRAINT ck_roster_cells_origin CHECK (origin IN ('MANUAL', 'SOLVER')),
    waived        BOOLEAN     NOT NULL DEFAULT FALSE,
    forced        BOOLEAN     NOT NULL DEFAULT FALSE,
    -- 일정 하나는 칸 하나(retired 포함). 일정을 진짜로 지우는 길(탈퇴 파기)은 칸의 이음만 비운다.
    schedule_id   UUID CONSTRAINT uq_roster_cells_schedule UNIQUE REFERENCES schedules (id) ON DELETE SET NULL,
    swap_id       UUID REFERENCES roster_swaps (id) ON DELETE SET NULL,
    -- 게시본에서 빠졌지만 일정이 남는 칸. 일정이 없는 칸은 빠질 때 지운다.
    retired_at    TIMESTAMPTZ,
    created_at    TIMESTAMPTZ NOT NULL,
    updated_at    TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_roster_cells_shift FOREIGN KEY (roster_id, shift_type_id) REFERENCES shift_types (roster_id, id),
    CONSTRAINT fk_roster_cells_position FOREIGN KEY (roster_id, position_id) REFERENCES roster_positions (roster_id, id)
);
CREATE UNIQUE INDEX uq_roster_cells_live ON roster_cells (roster_id, user_id, work_date, shift_type_id) WHERE retired_at IS NULL;
CREATE INDEX idx_roster_cells_user ON roster_cells (user_id, work_date);

CREATE TABLE roster_draft_cells (
    id            UUID PRIMARY KEY,
    roster_id     UUID        NOT NULL REFERENCES rosters (id) ON DELETE CASCADE,
    user_id       UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    work_date     DATE        NOT NULL,
    shift_type_id UUID        NOT NULL,
    position_id   UUID,
    origin        VARCHAR(16) NOT NULL CONSTRAINT ck_roster_draft_cells_origin CHECK (origin IN ('MANUAL', 'SOLVER')),
    waived        BOOLEAN     NOT NULL DEFAULT FALSE,
    forced        BOOLEAN     NOT NULL DEFAULT FALSE,
    swap_id       UUID REFERENCES roster_swaps (id) ON DELETE SET NULL,
    created_at    TIMESTAMPTZ NOT NULL,
    updated_at    TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_roster_draft_cells_cell UNIQUE (roster_id, user_id, work_date, shift_type_id),
    CONSTRAINT fk_roster_draft_cells_shift FOREIGN KEY (roster_id, shift_type_id) REFERENCES shift_types (roster_id, id),
    CONSTRAINT fk_roster_draft_cells_position FOREIGN KEY (roster_id, position_id) REFERENCES roster_positions (roster_id, id)
);

-- 게시본(지금 차수)의 칸 — id·일정·바뀐 칸 표시 그대로.
INSERT INTO roster_cells (id, roster_id, user_id, work_date, shift_type_id, position_id, origin, waived, forced, schedule_id, swap_id,
                          retired_at, created_at, updated_at)
SELECT a.id, a.roster_id, a.user_id, a.work_date, a.shift_type_id, a.position_id, a.origin, a.waived, a.forced, a.schedule_id, a.swap_id,
       NULL, a.created_at, a.updated_at
  FROM roster_assignments a JOIN rosters r ON r.id = a.roster_id
 WHERE r.published_revision > 0 AND a.revision = r.published_revision;

-- 게시본에 없는 일정의 칸 — 일정마다 그것을 이은 가장 최근 차수의 줄(지금 shiftsOfSchedules가 고르는 줄)을 retired로. 빠진 때는 그 다음 차수를
-- 만든 때(없으면 근무표를 마지막으로 고친 때) — 읽는 곳은 "빠졌나"만 본다.
INSERT INTO roster_cells (id, roster_id, user_id, work_date, shift_type_id, position_id, origin, waived, forced, schedule_id, swap_id,
                          retired_at, created_at, updated_at)
SELECT DISTINCT ON (a.schedule_id)
       a.id, a.roster_id, a.user_id, a.work_date, a.shift_type_id, a.position_id, a.origin, a.waived, a.forced, a.schedule_id, a.swap_id,
       COALESCE((SELECT MIN(n.created_at) FROM roster_assignments n WHERE n.roster_id = a.roster_id AND n.revision = a.revision + 1),
                r.updated_at),
       a.created_at, a.updated_at
  FROM roster_assignments a JOIN rosters r ON r.id = a.roster_id
 WHERE a.schedule_id IS NOT NULL AND a.revision <= r.published_revision
   AND NOT EXISTS (SELECT 1 FROM roster_assignments p
                    WHERE p.roster_id = a.roster_id AND p.schedule_id = a.schedule_id AND p.revision = r.published_revision)
 ORDER BY a.schedule_id, a.revision DESC;

-- 다듬기 — 미게시 근무표는 차수 1, 게시된 근무표는 게시 + 1. 바뀐 칸 표시 그대로.
INSERT INTO roster_draft_cells (id, roster_id, user_id, work_date, shift_type_id, position_id, origin, waived, forced, swap_id,
                                created_at, updated_at)
SELECT a.id, a.roster_id, a.user_id, a.work_date, a.shift_type_id, a.position_id, a.origin, a.waived, a.forced, a.swap_id,
       a.created_at, a.updated_at
  FROM roster_assignments a JOIN rosters r ON r.id = a.roster_id
 WHERE a.revision = r.published_revision + 1;

-- ============================================================ 2. 계산 결과: 대안 칸·되돌리기 사진·부족 칸
CREATE TABLE roster_candidate_cells (
    candidate_id  UUID     NOT NULL REFERENCES roster_candidates (id) ON DELETE CASCADE,
    sort_order    SMALLINT NOT NULL CONSTRAINT ck_roster_candidate_cells_sort_order CHECK (sort_order >= 0),
    user_id       UUID     NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    work_date     DATE     NOT NULL,
    shift_type_id UUID     NOT NULL REFERENCES shift_types (id) ON DELETE CASCADE,
    position_id   UUID REFERENCES roster_positions (id) ON DELETE CASCADE,
    PRIMARY KEY (candidate_id, sort_order)
);

-- 빈 칸만 채우기를 적용하기 전 다듬기(되돌리기가 읽는 이력). 적용한 대안(applied_at)만 줄을 가진다 — 빈 다듬기에 적용했으면 줄이 없다.
CREATE TABLE roster_draft_undo_cells (
    candidate_id  UUID        NOT NULL REFERENCES roster_candidates (id) ON DELETE CASCADE,
    sort_order    SMALLINT    NOT NULL CONSTRAINT ck_roster_draft_undo_cells_sort_order CHECK (sort_order >= 0),
    user_id       UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    work_date     DATE        NOT NULL,
    shift_type_id UUID        NOT NULL REFERENCES shift_types (id) ON DELETE CASCADE,
    position_id   UUID REFERENCES roster_positions (id) ON DELETE CASCADE,
    origin        VARCHAR(16) NOT NULL CONSTRAINT ck_roster_draft_undo_cells_origin CHECK (origin IN ('MANUAL', 'SOLVER')),
    waived        BOOLEAN     NOT NULL,
    forced        BOOLEAN     NOT NULL,
    PRIMARY KEY (candidate_id, sort_order)
);

CREATE TABLE roster_solve_shortages (
    run_id        UUID     NOT NULL REFERENCES roster_solve_runs (id) ON DELETE CASCADE,
    sort_order    SMALLINT NOT NULL CONSTRAINT ck_roster_solve_shortages_sort_order CHECK (sort_order >= 0),
    work_date     DATE     NOT NULL,
    shift_type_id UUID     NOT NULL REFERENCES shift_types (id) ON DELETE CASCADE,
    position_id   UUID REFERENCES roster_positions (id) ON DELETE CASCADE,
    needed        INT      NOT NULL CONSTRAINT ck_roster_solve_shortages_needed CHECK (needed >= 0),
    available     INT      NOT NULL CONSTRAINT ck_roster_solve_shortages_available CHECK (available >= 0),
    PRIMARY KEY (run_id, sort_order)
);

-- 부족 칸에 그날 "안 돼요"를 낸 사람(다시 묻기의 대상), 차례대로.
CREATE TABLE roster_solve_shortage_users (
    run_id         UUID     NOT NULL,
    shortage_order SMALLINT NOT NULL,
    sort_order     SMALLINT NOT NULL CONSTRAINT ck_roster_solve_shortage_users_sort_order CHECK (sort_order >= 0),
    user_id        UUID     NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    PRIMARY KEY (run_id, shortage_order, sort_order),
    CONSTRAINT fk_roster_solve_shortage_users_shortage FOREIGN KEY (run_id, shortage_order)
        REFERENCES roster_solve_shortages (run_id, sort_order) ON DELETE CASCADE
);

INSERT INTO roster_candidate_cells (candidate_id, sort_order, user_id, work_date, shift_type_id, position_id)
SELECT d.id, e.o - 1, (e.c ->> 'userId')::uuid, (e.c ->> 'date')::date, (e.c ->> 'shiftId')::uuid, (e.c ->> 'positionId')::uuid
  FROM roster_candidates d, jsonb_array_elements(d.assignments) WITH ORDINALITY e(c, o);

INSERT INTO roster_draft_undo_cells (candidate_id, sort_order, user_id, work_date, shift_type_id, position_id, origin, waived, forced)
SELECT d.id, e.o - 1, (e.c ->> 'userId')::uuid, (e.c ->> 'date')::date, (e.c ->> 'shiftId')::uuid, (e.c ->> 'positionId')::uuid,
       e.c ->> 'origin', (e.c -> 'waived')::boolean, (e.c -> 'forced')::boolean
  FROM roster_candidates d, jsonb_array_elements(d.previous_assignments) WITH ORDINALITY e(c, o)
 WHERE jsonb_typeof(d.previous_assignments) = 'array';

INSERT INTO roster_solve_shortages (run_id, sort_order, work_date, shift_type_id, position_id, needed, available)
SELECT s.id, e.o - 1, (e.c ->> 'date')::date, (e.c ->> 'shiftId')::uuid, (e.c ->> 'positionId')::uuid, (e.c ->> 'needed')::int,
       (e.c ->> 'available')::int
  FROM roster_solve_runs s, jsonb_array_elements(s.shortages) WITH ORDINALITY e(c, o)
 WHERE jsonb_typeof(s.shortages) = 'array';

INSERT INTO roster_solve_shortage_users (run_id, shortage_order, sort_order, user_id)
SELECT s.id, e.o - 1, u.o - 1, u.v::uuid
  FROM roster_solve_runs s, jsonb_array_elements(s.shortages) WITH ORDINALITY e(c, o),
       jsonb_array_elements_text(e.c -> 'unavailableUserIds') WITH ORDINALITY u(v, o)
 WHERE jsonb_typeof(s.shortages) = 'array';

-- 지문 → 다듬기 번호(위 함수 설명).
ALTER TABLE roster_solve_runs ADD COLUMN draft_version INT CONSTRAINT ck_roster_solve_runs_draft_version CHECK (draft_version >= 0);
UPDATE roster_solve_runs s SET draft_version = 0
 WHERE s.draft_hash IS NOT NULL AND s.draft_hash = pg_temp.redesign_b_draft_fingerprint(s.roster_id);
ALTER TABLE roster_candidates ADD COLUMN applied_version INT CONSTRAINT ck_roster_candidates_applied_version CHECK (applied_version >= 0);
UPDATE roster_candidates d SET applied_version = 0
  FROM roster_solve_runs s
 WHERE s.id = d.run_id AND d.applied_hash IS NOT NULL AND d.applied_hash = pg_temp.redesign_b_draft_fingerprint(s.roster_id);

-- ============================================================ 3. 옮긴 뒤 확인(옛 표를 지우기 전)
DO $$
DECLARE
    bad TEXT;
BEGIN
    -- 근무표마다 수.
    WITH after AS (
        SELECT r.id AS roster_id,
               (SELECT COUNT(*) FROM roster_cells c WHERE c.roster_id = r.id AND c.retired_at IS NULL) AS published,
               (SELECT COUNT(*) FROM roster_draft_cells c WHERE c.roster_id = r.id) AS draft,
               (SELECT COUNT(DISTINCT c.schedule_id) FROM roster_cells c WHERE c.roster_id = r.id) AS schedules,
               (SELECT COUNT(*) FROM roster_cells c WHERE c.roster_id = r.id AND c.retired_at IS NOT NULL) AS retired,
               (SELECT COUNT(*) FROM roster_cells c WHERE c.roster_id = r.id AND c.retired_at IS NULL AND c.swap_id IS NOT NULL)
                   AS published_swaps,
               (SELECT COUNT(*) FROM roster_draft_cells c WHERE c.roster_id = r.id AND c.swap_id IS NOT NULL) AS draft_swaps
          FROM rosters r)
    SELECT string_agg(roster_id::text, ', ') INTO bad FROM (
        (SELECT * FROM redesign_b_roster_counts EXCEPT SELECT * FROM after)
        UNION (SELECT * FROM after EXCEPT SELECT * FROM redesign_b_roster_counts)) x;
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'redesign B roster cell counts differ before/after: %', bad;
    END IF;

    -- 줄마다 — 게시본·다듬기가 옛 차수 줄과 같다(일정·바뀐 칸 표시 포함).
    SELECT string_agg(DISTINCT x.roster_id::text, ', ') INTO bad FROM (
        (SELECT a.roster_id, a.user_id, a.work_date, a.shift_type_id, a.position_id, a.origin, a.waived, a.forced, a.schedule_id, a.swap_id
           FROM roster_assignments a JOIN rosters r ON r.id = a.roster_id
          WHERE r.published_revision > 0 AND a.revision = r.published_revision
         EXCEPT
         SELECT roster_id, user_id, work_date, shift_type_id, position_id, origin, waived, forced, schedule_id, swap_id
           FROM roster_cells WHERE retired_at IS NULL)
        UNION ALL
        (SELECT a.roster_id, a.user_id, a.work_date, a.shift_type_id, a.position_id, a.origin, a.waived, a.forced, NULL::uuid, a.swap_id
           FROM roster_assignments a JOIN rosters r ON r.id = a.roster_id WHERE a.revision = r.published_revision + 1
         EXCEPT
         SELECT roster_id, user_id, work_date, shift_type_id, position_id, origin, waived, forced, NULL::uuid, swap_id
           FROM roster_draft_cells)) x;
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'redesign B moved cells differ from their old revision rows: %', bad;
    END IF;

    -- 이어진 일정은 모두 칸 하나가 가리킨다.
    SELECT string_agg(DISTINCT a.schedule_id::text, ', ') INTO bad
      FROM roster_assignments a
     WHERE a.schedule_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM roster_cells c WHERE c.schedule_id = a.schedule_id);
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'redesign B lost linked schedules: %', bad;
    END IF;

    WITH after_counts AS (
        SELECT 'candidate cells' AS what, COUNT(*) AS after FROM roster_candidate_cells
        UNION ALL SELECT 'undo snapshots', COUNT(*) FROM roster_candidates WHERE applied_at IS NOT NULL
        UNION ALL SELECT 'undo cells', COUNT(*) FROM roster_draft_undo_cells
        UNION ALL SELECT 'shortages', COUNT(*) FROM roster_solve_shortages
        UNION ALL SELECT 'shortage users', COUNT(*) FROM roster_solve_shortage_users
        UNION ALL SELECT 'swap cells', COUNT(*) FROM roster_swap_cells
        UNION ALL SELECT 'request days kept', COUNT(*) FROM roster_request_days WHERE deleted_at IS NULL
        UNION ALL SELECT 'swaps', COUNT(*) FROM roster_swaps)
    SELECT string_agg(c.what || ' ' || c.before || ' → ' || COALESCE(a.after::text, 'missing'), ', ') INTO bad
      FROM redesign_b_counts c LEFT JOIN after_counts a ON a.what = c.what
     WHERE a.after IS DISTINCT FROM c.before;
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'redesign B counts differ before/after: %', bad;
    END IF;

    -- 대안·사진 칸이 JSON과 같은 차례로 같은 값이다.
    SELECT string_agg(DISTINCT x.id::text, ', ') INTO bad FROM (
        (SELECT d.id, e.o - 1 AS n, e.c ->> 'userId' AS u, e.c ->> 'date' AS w, e.c ->> 'shiftId' AS s, e.c ->> 'positionId' AS p,
                NULL AS g, NULL AS v, NULL AS f
           FROM roster_candidates d, jsonb_array_elements(d.assignments) WITH ORDINALITY e(c, o)
         EXCEPT
         SELECT candidate_id, sort_order, user_id::text, to_char(work_date, 'YYYY-MM-DD'), shift_type_id::text, position_id::text,
                NULL, NULL, NULL
           FROM roster_candidate_cells)
        UNION ALL
        (SELECT d.id, e.o - 1, e.c ->> 'userId', e.c ->> 'date', e.c ->> 'shiftId', e.c ->> 'positionId', e.c ->> 'origin',
                e.c ->> 'waived', e.c ->> 'forced'
           FROM roster_candidates d, jsonb_array_elements(d.previous_assignments) WITH ORDINALITY e(c, o)
          WHERE jsonb_typeof(d.previous_assignments) = 'array'
         EXCEPT
         SELECT candidate_id, sort_order, user_id::text, to_char(work_date, 'YYYY-MM-DD'), shift_type_id::text, position_id::text,
                origin, waived::text, forced::text
           FROM roster_draft_undo_cells)) x;
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'redesign B candidate or undo cells differ from their JSON: %', bad;
    END IF;
END $$;

-- ============================================================ 4. 옛 표·칸 지우기, 바뀐 제약
DROP TABLE roster_assignments;
ALTER TABLE roster_candidates DROP COLUMN assignments, DROP COLUMN previous_assignments, DROP COLUMN applied_hash,
                              DROP COLUMN roster_id;
ALTER TABLE roster_solve_runs DROP COLUMN draft_hash, DROP COLUMN shortages;

-- 바꾸기 칸: 부모의 복사(roster_id)와 상태의 복사(is_open)를 지운다. 근무·포지션은 id로 건다(같은 근무표인지는 점검 조회문이 부모를 거쳐 본다).
DROP INDEX uq_roster_swap_cells_open;
ALTER TABLE roster_swap_cells DROP CONSTRAINT fk_roster_swap_cells_shift, DROP CONSTRAINT fk_roster_swap_cells_position;
ALTER TABLE roster_swap_cells DROP COLUMN is_open, DROP COLUMN roster_id;
ALTER TABLE roster_swap_cells
    ADD CONSTRAINT fk_roster_swap_cells_shift FOREIGN KEY (shift_type_id) REFERENCES shift_types (id) ON DELETE CASCADE,
    ADD CONSTRAINT fk_roster_swap_cells_position FOREIGN KEY (position_id) REFERENCES roster_positions (id) ON DELETE CASCADE;

-- 신청 날: 최신만.
DELETE FROM roster_request_days WHERE deleted_at IS NOT NULL;
DROP INDEX uq_roster_request_days_date;
ALTER TABLE roster_request_days DROP COLUMN deleted_at;
ALTER TABLE roster_request_days ADD CONSTRAINT uq_roster_request_days_date UNIQUE (roster_id, user_id, work_date);

-- 바꾸기 기록은 계정 파기에도 남는다(사람만 비운다). 비워진 상대 때문에 "맞교환·넘기기는 상대가 있다" CHECK는 지킬 수 없다 — 만드는 길이
-- 지킨다(RosterSwap.create·RequestRosterSwap).
ALTER TABLE roster_swaps DROP CONSTRAINT ck_roster_swaps_target;
ALTER TABLE roster_swaps ALTER COLUMN requester_id DROP NOT NULL;
ALTER TABLE roster_swaps DROP CONSTRAINT roster_swaps_requester_id_fkey, DROP CONSTRAINT roster_swaps_target_id_fkey;
ALTER TABLE roster_swaps
    ADD CONSTRAINT roster_swaps_requester_id_fkey FOREIGN KEY (requester_id) REFERENCES users (id) ON DELETE SET NULL,
    ADD CONSTRAINT roster_swaps_target_id_fkey FOREIGN KEY (target_id) REFERENCES users (id) ON DELETE SET NULL;

DROP FUNCTION pg_temp.redesign_b_draft_fingerprint(UUID);
DROP TABLE redesign_b_roster_counts;
DROP TABLE redesign_b_counts;
