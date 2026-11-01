-- 재설계 PR-A: 근무 시간대 한 표 + 근무표 규칙 JSON → 표(설계: 모임·근무표·일정 재설계 2026-11-01 4-1·5-1·12절).
--
-- shift_types           개인 근무 종류의 시간대(category_shift_types)와 근무표의 시간대(rosters.rules.shifts[])를 한 표로. 소속은
--                       category_id(개인) 또는 roster_id(근무표) 하나다. 표는 최신 값만 들고(revision), 개인 시간대의 바뀌기 직전 값은
--                       shift_type_history에 쌓는다. 지우면 지움 표시(deleted_at) — 지난 근무가 계속 가리킨다. 종류를 지우면 종류
--                       행은 진짜로 지워지므로(DeleteCategory) 저장소가 먼저 시간대에 지움 표시를 하고 종류에서 떼어 둔다(category_id
--                       비움) — 그래서 "둘 중 하나" 검사는 지운 줄에만 "둘 다 없음"을 허락한다. 외래 키는 CASCADE다: 떼지 않은 줄이 종류와
--                       함께 사라지는 길은 탈퇴 파기(사용자 행 → 종류)뿐이고, 그때는 진짜로 지우는 것이 맞다(떼어 둔 줄은 파기가 따로 지운다).
--                       근무표 시간대는 근무표를 만들 때 정해지고 고치는 길이 없다 — revision 1 고정, 지움 표시 없음(근무표와 함께 간다).
-- shift_types.rule_id   근무표 시간대가 근무 규칙 안에서 갖던 id("open"). 앱·Omni가 보고 보내는 열쇠는 그대로 이것이다 — 응답 모양·값을
--                       바꾸지 않는다(설계 8절). 표끼리는 새 UUID(id)로 외래 키를 건다. 개인 시간대는 비어 있다.
-- 약칭 유일             살아 있는 줄끼리만, 지연 검사(EXCLUDE … DEFERRABLE) — 지운 "D"가 새 "D"를 막지 않고, D↔N 맞바꾸기 저장이 도중에
--                       걸리지 않게(부분 유니크 색인은 지연 검사가 안 된다).
-- roster_positions · roster_member_positions · roster_base_demands · roster_conditions · roster_pairs
--                       rules 덩어리의 positions·demand·conditions·pairs와 roster_members.position_ids. 목록 차례는 sort_order가 지킨다
--                       (응답의 배열 차례가 계약이다). 짝의 사람은 users 외래 키(SET NULL — 탈퇴 파기에도 줄은 남는다).
-- rosters.holiday_mode · swap_*  rules의 holidayMode·swap. swap이 없던 옛 덩어리는 읽을 때 채우던 기본값(켬·모임장 승인·24시간)으로.
-- 근무 id를 글로 담던 표  roster_day_demands·roster_assignments·roster_request_days·roster_asks·roster_swap_cells·roster_swap_shift_alerts의
--                       shift_id → shift_type_id(UUID), position_id(글) → position_id(UUID). 같은 근무표의 줄만 가리키게 (roster_id, id)로
--                       건다. 계산 결과 JSON(roster_candidates.assignments·previous_assignments, roster_solve_runs.shortages)의 shiftId·
--                       positionId도 새 UUID 글로 바꾼다(PR-B가 표로 옮긴다).
-- 인원 상한            기본 필요 인원 0..9, 특정 날 인원 0..99 — 앱 화면과 같은 서로 다른 두 값(지금 코드와 같다).
-- 지우는 것             rosters.rules·rules_version, roster_members.position_ids. 근무 규칙 틀(roster_templates.body)은 JSON 그대로다.
--
-- 멈춤: rules에 없는 근무·포지션 id를 가리키는 줄(고아)이 하나라도 있거나, 덩어리 모양이 읽던 모양과 다르거나, 옮기기 전후 수가 어긋나면
--       예외로 멈춘다 — 이 파일 전체가 한 트랜잭션이라 아무것도 바뀌지 않는다. 지운 근무표·지운 틀도 옮긴다.

-- ============================================================ 0. 옮기기 전 확인
DO $$
DECLARE
    bad TEXT;
BEGIN
    -- RuleBookJson이 읽던 모양: 판 1, 배열 다섯과 공휴일 방식은 꼭 있고, swap만 없을 수 있다.
    SELECT string_agg(id::text, ', ') INTO bad
      FROM rosters
     WHERE (rules ->> 'version') IS DISTINCT FROM '1'
        OR jsonb_typeof(rules -> 'positions') IS DISTINCT FROM 'array'
        OR jsonb_typeof(rules -> 'shifts') IS DISTINCT FROM 'array'
        OR jsonb_typeof(rules -> 'demand') IS DISTINCT FROM 'array'
        OR jsonb_typeof(rules -> 'conditions') IS DISTINCT FROM 'array'
        OR jsonb_typeof(rules -> 'pairs') IS DISTINCT FROM 'array'
        OR rules ->> 'holidayMode' IS NULL
        OR (jsonb_typeof(rules -> 'swap') IS NOT NULL AND jsonb_typeof(rules -> 'swap') NOT IN ('object', 'null'));
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'roster rules have an unexpected shape: %', bad;
    END IF;

    -- 고아: 근무표에 딸린 줄이 그 근무표 rules에 없는 근무·포지션 id를 가리킨다. 지금 코드는 조용히 건너뛰지만 옮기기는 멈춘다(설계 12절).
    WITH shift_keys AS (
        SELECT r.id AS roster_id, s ->> 'id' AS k FROM rosters r, jsonb_array_elements(r.rules -> 'shifts') s),
         position_keys AS (
        SELECT r.id AS roster_id, p ->> 'id' AS k FROM rosters r, jsonb_array_elements(r.rules -> 'positions') p),
         cells AS (
        SELECT 'candidates' AS source, d.roster_id, c FROM roster_candidates d, jsonb_array_elements(d.assignments) c
        UNION ALL
        SELECT 'undo', d.roster_id, c FROM roster_candidates d, jsonb_array_elements(d.previous_assignments) c
         WHERE jsonb_typeof(d.previous_assignments) = 'array'
        UNION ALL
        SELECT 'shortages', r.roster_id, c FROM roster_solve_runs r, jsonb_array_elements(r.shortages) c
         WHERE jsonb_typeof(r.shortages) = 'array'
        UNION ALL
        SELECT 'demand', r.id, c FROM rosters r, jsonb_array_elements(r.rules -> 'demand') c),
         used AS (
        SELECT 'assignments' AS source, roster_id, shift_id, position_id FROM roster_assignments
        UNION ALL SELECT 'day_demands', roster_id, shift_id, position_id FROM roster_day_demands
        UNION ALL SELECT 'request_days', roster_id, shift_id, NULL FROM roster_request_days WHERE shift_id IS NOT NULL
        UNION ALL SELECT 'asks', roster_id, shift_id, position_id FROM roster_asks
        UNION ALL SELECT 'swap_cells', roster_id, shift_id, position_id FROM roster_swap_cells
        UNION ALL SELECT 'swap_shift_alerts', roster_id, shift_id, NULL FROM roster_swap_shift_alerts
        UNION ALL SELECT 'members', m.roster_id, NULL, p FROM roster_members m, unnest(m.position_ids) p
        UNION ALL SELECT source, roster_id, COALESCE(c ->> 'shiftId', '<none>'), c ->> 'positionId' FROM cells)
    SELECT string_agg(DISTINCT u.source || ' ' || u.roster_id || ' ' || COALESCE(u.shift_id, '-') || '/' || COALESCE(u.position_id, '-'), '; ')
      INTO bad
      FROM used u
     WHERE (u.shift_id IS NOT NULL
            AND NOT EXISTS (SELECT 1 FROM shift_keys k WHERE k.roster_id = u.roster_id AND k.k = u.shift_id))
        OR (u.position_id IS NOT NULL
            AND NOT EXISTS (SELECT 1 FROM position_keys k WHERE k.roster_id = u.roster_id AND k.k = u.position_id));
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'roster rows refer to shift or position ids missing from their roster rules (orphans): %', bad;
    END IF;
END $$;

-- 옮기기 전 수(끝에서 맞댄다).
CREATE TEMPORARY TABLE redesign_a_counts (what TEXT PRIMARY KEY, before BIGINT NOT NULL);
INSERT INTO redesign_a_counts (what, before)
SELECT 'personal shift types', COUNT(*) FROM category_shift_types
UNION ALL SELECT 'roster shift types', COUNT(*) FROM rosters r, jsonb_array_elements(r.rules -> 'shifts')
UNION ALL SELECT 'roster positions', COUNT(*) FROM rosters r, jsonb_array_elements(r.rules -> 'positions')
UNION ALL SELECT 'roster base demands', COUNT(*) FROM rosters r, jsonb_array_elements(r.rules -> 'demand')
UNION ALL SELECT 'roster conditions', COUNT(*) FROM rosters r, jsonb_array_elements(r.rules -> 'conditions')
UNION ALL SELECT 'roster pairs', COUNT(*) FROM rosters r, jsonb_array_elements(r.rules -> 'pairs')
UNION ALL SELECT 'roster member positions', COUNT(*) FROM roster_members m, unnest(m.position_ids)
UNION ALL SELECT 'rosters', COUNT(*) FROM rosters
UNION ALL SELECT 'day demands', COUNT(*) FROM roster_day_demands
UNION ALL SELECT 'day demands with position', COUNT(*) FROM roster_day_demands WHERE position_id IS NOT NULL
UNION ALL SELECT 'assignments', COUNT(*) FROM roster_assignments
UNION ALL SELECT 'assignments with position', COUNT(*) FROM roster_assignments WHERE position_id IS NOT NULL
UNION ALL SELECT 'request days with shift', COUNT(*) FROM roster_request_days WHERE shift_id IS NOT NULL
UNION ALL SELECT 'asks', COUNT(*) FROM roster_asks
UNION ALL SELECT 'asks with position', COUNT(*) FROM roster_asks WHERE position_id IS NOT NULL
UNION ALL SELECT 'swap cells', COUNT(*) FROM roster_swap_cells
UNION ALL SELECT 'swap cells with position', COUNT(*) FROM roster_swap_cells WHERE position_id IS NOT NULL
UNION ALL SELECT 'swap shift alerts', COUNT(*) FROM roster_swap_shift_alerts
UNION ALL SELECT 'candidate cells', COALESCE(SUM(jsonb_array_length(assignments)), 0) FROM roster_candidates
UNION ALL SELECT 'undo cells', COALESCE(SUM(jsonb_array_length(previous_assignments)), 0)
            FROM roster_candidates WHERE jsonb_typeof(previous_assignments) = 'array'
UNION ALL SELECT 'shortage cells', COALESCE(SUM(jsonb_array_length(shortages)), 0)
            FROM roster_solve_runs WHERE jsonb_typeof(shortages) = 'array';

-- ============================================================ 1. shift_types(개인 시간대 표를 넓힌다)
ALTER TABLE category_shift_types RENAME TO shift_types;
ALTER TABLE shift_types RENAME CONSTRAINT category_shift_types_pkey TO shift_types_pkey;
ALTER TABLE shift_types RENAME CONSTRAINT ck_category_shift_types_time TO ck_shift_types_time;
ALTER TABLE shift_types RENAME CONSTRAINT category_shift_types_break_minutes_check TO ck_shift_types_break_minutes;
ALTER TABLE shift_types RENAME CONSTRAINT category_shift_types_sort_order_check TO ck_shift_types_sort_order;
ALTER INDEX idx_category_shift_types_category RENAME TO idx_shift_types_category;
ALTER TABLE shift_types DROP CONSTRAINT uq_category_shift_types_code;
ALTER TABLE shift_types DROP CONSTRAINT category_shift_types_category_id_fkey;

ALTER TABLE shift_types
    ALTER COLUMN category_id DROP NOT NULL,
    ADD COLUMN roster_id  UUID REFERENCES rosters (id) ON DELETE CASCADE,
    ADD COLUMN rule_id    VARCHAR(40),
    ADD COLUMN revision   INT NOT NULL DEFAULT 1,
    ADD COLUMN deleted_at TIMESTAMPTZ,
    ADD CONSTRAINT fk_shift_types_category FOREIGN KEY (category_id) REFERENCES schedule_categories (id) ON DELETE CASCADE,
    ADD CONSTRAINT ck_shift_types_revision CHECK (revision >= 1),
    -- 소속은 하나. 둘 다 없는 줄은 종류째 지워진(지움 표시가 먼저 된) 개인 시간대뿐이다.
    ADD CONSTRAINT ck_shift_types_owner CHECK (
        num_nonnulls(category_id, roster_id) = 1 OR (num_nonnulls(category_id, roster_id) = 0 AND deleted_at IS NOT NULL)),
    ADD CONSTRAINT ck_shift_types_rule_id CHECK ((roster_id IS NULL) = (rule_id IS NULL)),
    ADD CONSTRAINT ck_shift_types_roster_fixed CHECK (roster_id IS NULL OR (revision = 1 AND deleted_at IS NULL)),
    ADD CONSTRAINT uq_shift_types_roster_rule UNIQUE (roster_id, rule_id),
    -- 근무표 표들이 같은 근무표의 시간대만 가리키게 거는 짝.
    ADD CONSTRAINT uq_shift_types_roster_id UNIQUE (roster_id, id),
    ADD CONSTRAINT ex_shift_types_category_code
        EXCLUDE USING btree (category_id WITH =, code WITH =) WHERE (deleted_at IS NULL) DEFERRABLE INITIALLY DEFERRED,
    ADD CONSTRAINT ex_shift_types_roster_code
        EXCLUDE USING btree (roster_id WITH =, code WITH =) WHERE (deleted_at IS NULL) DEFERRABLE INITIALLY DEFERRED;

ALTER TABLE shift_types ALTER COLUMN revision DROP DEFAULT;

-- 개인 시간대의 바뀌기 직전 값. 최신 값은 들지 않는다(shift_types에 있다). valid_from~valid_to 동안 그 revision이었다.
CREATE TABLE shift_type_history (
    shift_type_id UUID        NOT NULL REFERENCES shift_types (id) ON DELETE CASCADE,
    revision      INT         NOT NULL CHECK (revision >= 1),
    name          VARCHAR(20) NOT NULL,
    code          VARCHAR(3)  NOT NULL,
    start_time    TIME        NOT NULL,
    end_time      TIME        NOT NULL,
    break_minutes INT         NOT NULL CHECK (break_minutes >= 0),
    night         BOOLEAN     NOT NULL,
    color         VARCHAR(16),
    valid_from    TIMESTAMPTZ NOT NULL,
    valid_to      TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (shift_type_id, revision),
    CONSTRAINT ck_shift_type_history_valid CHECK (valid_from <= valid_to)
);

-- 근무표 시간대: rules.shifts[]를 차례대로.
INSERT INTO shift_types (id, roster_id, rule_id, name, code, start_time, end_time, break_minutes, night, color, sort_order,
                         revision, created_at, updated_at)
SELECT gen_random_uuid(), r.id, s ->> 'id', s ->> 'name', s ->> 'code', (s ->> 'start')::time, (s ->> 'end')::time,
       (s ->> 'breakMinutes')::int, (s ->> 'night')::boolean, s ->> 'color', (o - 1)::int, 1, r.created_at, r.created_at
  FROM rosters r, jsonb_array_elements(r.rules -> 'shifts') WITH ORDINALITY AS e(s, o);

CREATE INDEX idx_shift_types_roster ON shift_types (roster_id, sort_order) WHERE roster_id IS NOT NULL;

-- ============================================================ 2. 포지션
CREATE TABLE roster_positions (
    id         UUID        PRIMARY KEY,
    roster_id  UUID        NOT NULL REFERENCES rosters (id) ON DELETE CASCADE,
    -- 근무 규칙 안의 id("barista"). 앱·Omni가 보고 보내는 열쇠다.
    rule_id    VARCHAR(40) NOT NULL,
    name       VARCHAR(20) NOT NULL,
    short_name VARCHAR(3)  NOT NULL,
    sort_order INT         NOT NULL CHECK (sort_order >= 0),
    CONSTRAINT uq_roster_positions_rule UNIQUE (roster_id, rule_id),
    CONSTRAINT uq_roster_positions_short_name UNIQUE (roster_id, short_name),
    CONSTRAINT uq_roster_positions_roster_id UNIQUE (roster_id, id)
);

INSERT INTO roster_positions (id, roster_id, rule_id, name, short_name, sort_order)
SELECT gen_random_uuid(), r.id, p ->> 'id', p ->> 'name', p ->> 'shortName', (o - 1)::int
  FROM rosters r, jsonb_array_elements(r.rules -> 'positions') WITH ORDINALITY AS e(p, o);

-- 멤버가 할 수 있는 포지션(roster_members.position_ids의 차례 그대로).
CREATE TABLE roster_member_positions (
    roster_id   UUID NOT NULL,
    user_id     UUID NOT NULL,
    position_id UUID NOT NULL,
    sort_order  INT  NOT NULL CHECK (sort_order >= 0),
    PRIMARY KEY (roster_id, user_id, position_id),
    CONSTRAINT fk_roster_member_positions_member FOREIGN KEY (roster_id, user_id)
        REFERENCES roster_members (roster_id, user_id) ON DELETE CASCADE,
    CONSTRAINT fk_roster_member_positions_position FOREIGN KEY (roster_id, position_id)
        REFERENCES roster_positions (roster_id, id)
);

INSERT INTO roster_member_positions (roster_id, user_id, position_id, sort_order)
SELECT m.roster_id, m.user_id, p.id, (e.o - 1)::int
  FROM roster_members m
 CROSS JOIN unnest(m.position_ids) WITH ORDINALITY AS e(k, o)
  JOIN roster_positions p ON p.roster_id = m.roster_id AND p.rule_id = e.k;

ALTER TABLE roster_members DROP COLUMN position_ids;

-- ============================================================ 3. 필요 인원·근무 조건·짝·근무표 칸
CREATE TABLE roster_base_demands (
    roster_id     UUID     NOT NULL REFERENCES rosters (id) ON DELETE CASCADE,
    shift_type_id UUID     NOT NULL,
    -- 포지션 없는 근무 규칙이면 비어 있다.
    position_id   UUID,
    -- 기본 필요 인원은 0..9(앱 화면·Demand.MAX_COUNT). 특정 날 인원(roster_day_demands)은 0..99로 다른 값이다.
    weekday       SMALLINT NOT NULL CHECK (weekday BETWEEN 0 AND 9),
    weekend       SMALLINT NOT NULL CHECK (weekend BETWEEN 0 AND 9),
    sort_order    INT      NOT NULL CHECK (sort_order >= 0),
    CONSTRAINT uq_roster_base_demands_cell UNIQUE NULLS NOT DISTINCT (roster_id, shift_type_id, position_id),
    CONSTRAINT fk_roster_base_demands_shift FOREIGN KEY (roster_id, shift_type_id) REFERENCES shift_types (roster_id, id),
    CONSTRAINT fk_roster_base_demands_position FOREIGN KEY (roster_id, position_id) REFERENCES roster_positions (roster_id, id)
);

INSERT INTO roster_base_demands (roster_id, shift_type_id, position_id, weekday, weekend, sort_order)
SELECT r.id, st.id, p.id, (d ->> 'weekday')::smallint, (d ->> 'weekend')::smallint, (o - 1)::int
  FROM rosters r
 CROSS JOIN jsonb_array_elements(r.rules -> 'demand') WITH ORDINALITY AS e(d, o)
  JOIN shift_types st ON st.roster_id = r.id AND st.rule_id = d ->> 'shiftId'
  LEFT JOIN roster_positions p ON p.roster_id = r.id AND p.rule_id = d ->> 'positionId';

-- 근무 조건(목록에 없으면 꺼짐). 종류는 근무표 안에서 한 번.
CREATE TABLE roster_conditions (
    roster_id  UUID        NOT NULL REFERENCES rosters (id) ON DELETE CASCADE,
    type       VARCHAR(32) NOT NULL,
    value      INT,
    hard       BOOLEAN     NOT NULL,
    sort_order INT         NOT NULL CHECK (sort_order >= 0),
    PRIMARY KEY (roster_id, type)
);

INSERT INTO roster_conditions (roster_id, type, value, hard, sort_order)
SELECT r.id, c ->> 'type', (c ->> 'value')::int, (c ->> 'hard')::boolean, (o - 1)::int
  FROM rosters r, jsonb_array_elements(r.rules -> 'conditions') WITH ORDINALITY AS e(c, o);

-- 짝(함께·따로 근무). 사람은 users를 가리키고, 탈퇴 파기로 사람이 사라지면 그 칸만 빈다 — 그런 짝은 규칙을 읽을 때 빠진다.
CREATE TABLE roster_pairs (
    roster_id      UUID        NOT NULL REFERENCES rosters (id) ON DELETE CASCADE,
    sort_order     INT         NOT NULL CHECK (sort_order >= 0),
    kind           VARCHAR(16) NOT NULL,
    first_user_id  UUID REFERENCES users (id) ON DELETE SET NULL,
    second_user_id UUID REFERENCES users (id) ON DELETE SET NULL,
    from_date      DATE,
    to_date        DATE,
    hard           BOOLEAN     NOT NULL,
    PRIMARY KEY (roster_id, sort_order),
    CONSTRAINT ck_roster_pairs_range CHECK (from_date IS NULL OR to_date IS NULL OR from_date <= to_date)
);

-- 이미 파기된 사람(users 행 없음)을 가리키던 짝은 외래 키 SET NULL과 같은 모양으로 옮긴다.
INSERT INTO roster_pairs (roster_id, sort_order, kind, first_user_id, second_user_id, from_date, to_date, hard)
SELECT r.id, (o - 1)::int, x ->> 'kind',
       (SELECT u.id FROM users u WHERE u.id = (x ->> 'first')::uuid),
       (SELECT u.id FROM users u WHERE u.id = (x ->> 'second')::uuid),
       (x ->> 'from')::date, (x ->> 'to')::date, (x ->> 'hard')::boolean
  FROM rosters r, jsonb_array_elements(r.rules -> 'pairs') WITH ORDINALITY AS e(x, o);

ALTER TABLE rosters
    ADD COLUMN holiday_mode        VARCHAR(16),
    ADD COLUMN swap_enabled        BOOLEAN,
    ADD COLUMN swap_owner_approval BOOLEAN,
    ADD COLUMN swap_lock_hours     INT;

UPDATE rosters
   SET holiday_mode = rules ->> 'holidayMode',
       swap_enabled = COALESCE((rules -> 'swap' ->> 'enabled')::boolean, TRUE),
       swap_owner_approval = COALESCE((rules -> 'swap' ->> 'ownerApproval')::boolean, TRUE),
       swap_lock_hours = COALESCE((rules -> 'swap' ->> 'lockHours')::int, 24);

ALTER TABLE rosters
    ALTER COLUMN holiday_mode SET NOT NULL,
    ALTER COLUMN swap_enabled SET NOT NULL,
    ALTER COLUMN swap_owner_approval SET NOT NULL,
    ALTER COLUMN swap_lock_hours SET NOT NULL,
    ADD CONSTRAINT ck_rosters_holiday_mode CHECK (holiday_mode IN ('WEEKEND', 'WEEKDAY', 'NONE')),
    ADD CONSTRAINT ck_rosters_swap_lock_hours CHECK (swap_lock_hours BETWEEN 0 AND 168);

-- ============================================================ 4. 근무 id를 글로 담던 표 → 새 UUID
-- 특정 날 인원
ALTER TABLE roster_day_demands ADD COLUMN shift_type_id UUID, ADD COLUMN position_ref UUID;
UPDATE roster_day_demands d SET shift_type_id = st.id
  FROM shift_types st WHERE st.roster_id = d.roster_id AND st.rule_id = d.shift_id;
UPDATE roster_day_demands d SET position_ref = p.id
  FROM roster_positions p WHERE p.roster_id = d.roster_id AND p.rule_id = d.position_id;
DROP INDEX uq_roster_day_demands_cell;
ALTER TABLE roster_day_demands DROP COLUMN shift_id, DROP COLUMN position_id;
ALTER TABLE roster_day_demands RENAME COLUMN position_ref TO position_id;
ALTER TABLE roster_day_demands
    ALTER COLUMN shift_type_id SET NOT NULL,
    ADD CONSTRAINT uq_roster_day_demands_cell UNIQUE NULLS NOT DISTINCT (roster_id, work_date, shift_type_id, position_id),
    ADD CONSTRAINT fk_roster_day_demands_shift FOREIGN KEY (roster_id, shift_type_id) REFERENCES shift_types (roster_id, id),
    ADD CONSTRAINT fk_roster_day_demands_position FOREIGN KEY (roster_id, position_id) REFERENCES roster_positions (roster_id, id);

-- 배정 칸(차수 구조는 PR-B가 바꾼다 — 여기서는 id만)
ALTER TABLE roster_assignments ADD COLUMN shift_type_id UUID, ADD COLUMN position_ref UUID;
UPDATE roster_assignments a SET shift_type_id = st.id
  FROM shift_types st WHERE st.roster_id = a.roster_id AND st.rule_id = a.shift_id;
UPDATE roster_assignments a SET position_ref = p.id
  FROM roster_positions p WHERE p.roster_id = a.roster_id AND p.rule_id = a.position_id;
ALTER TABLE roster_assignments DROP CONSTRAINT uq_roster_assignments_cell;
ALTER TABLE roster_assignments DROP COLUMN shift_id, DROP COLUMN position_id;
ALTER TABLE roster_assignments RENAME COLUMN position_ref TO position_id;
ALTER TABLE roster_assignments
    ALTER COLUMN shift_type_id SET NOT NULL,
    ADD CONSTRAINT uq_roster_assignments_cell UNIQUE (roster_id, revision, user_id, work_date, shift_type_id),
    ADD CONSTRAINT fk_roster_assignments_shift FOREIGN KEY (roster_id, shift_type_id) REFERENCES shift_types (roster_id, id),
    ADD CONSTRAINT fk_roster_assignments_position FOREIGN KEY (roster_id, position_id) REFERENCES roster_positions (roster_id, id);

-- 신청 날(원해요의 근무)
ALTER TABLE roster_request_days ADD COLUMN shift_type_id UUID;
UPDATE roster_request_days d SET shift_type_id = st.id
  FROM shift_types st WHERE st.roster_id = d.roster_id AND st.rule_id = d.shift_id;
ALTER TABLE roster_request_days DROP CONSTRAINT ck_roster_request_days_shift;
ALTER TABLE roster_request_days DROP COLUMN shift_id;
ALTER TABLE roster_request_days
    ADD CONSTRAINT ck_roster_request_days_shift CHECK ((kind = 'SHIFT_WISH') = (shift_type_id IS NOT NULL)),
    ADD CONSTRAINT fk_roster_request_days_shift FOREIGN KEY (roster_id, shift_type_id) REFERENCES shift_types (roster_id, id);

-- 물어보기
ALTER TABLE roster_asks ADD COLUMN shift_type_id UUID, ADD COLUMN position_ref UUID;
UPDATE roster_asks a SET shift_type_id = st.id
  FROM shift_types st WHERE st.roster_id = a.roster_id AND st.rule_id = a.shift_id;
UPDATE roster_asks a SET position_ref = p.id
  FROM roster_positions p WHERE p.roster_id = a.roster_id AND p.rule_id = a.position_id;
DROP INDEX uq_roster_asks_pending;
ALTER TABLE roster_asks DROP COLUMN shift_id, DROP COLUMN position_id;
ALTER TABLE roster_asks RENAME COLUMN position_ref TO position_id;
ALTER TABLE roster_asks
    ALTER COLUMN shift_type_id SET NOT NULL,
    ADD CONSTRAINT fk_roster_asks_shift FOREIGN KEY (roster_id, shift_type_id) REFERENCES shift_types (roster_id, id),
    ADD CONSTRAINT fk_roster_asks_position FOREIGN KEY (roster_id, position_id) REFERENCES roster_positions (roster_id, id);
CREATE UNIQUE INDEX uq_roster_asks_pending
    ON roster_asks (roster_id, user_id, work_date, shift_type_id) WHERE status = 'PENDING';

-- 근무 바꾸기의 걸린 칸(is_open·roster_id 복사는 PR-B가 지운다)
ALTER TABLE roster_swap_cells ADD COLUMN shift_type_id UUID, ADD COLUMN position_ref UUID;
UPDATE roster_swap_cells c SET shift_type_id = st.id
  FROM shift_types st WHERE st.roster_id = c.roster_id AND st.rule_id = c.shift_id;
UPDATE roster_swap_cells c SET position_ref = p.id
  FROM roster_positions p WHERE p.roster_id = c.roster_id AND p.rule_id = c.position_id;
DROP INDEX uq_roster_swap_cells_open;
ALTER TABLE roster_swap_cells DROP COLUMN shift_id, DROP COLUMN position_id;
ALTER TABLE roster_swap_cells RENAME COLUMN position_ref TO position_id;
ALTER TABLE roster_swap_cells
    ALTER COLUMN shift_type_id SET NOT NULL,
    ADD CONSTRAINT fk_roster_swap_cells_shift FOREIGN KEY (roster_id, shift_type_id) REFERENCES shift_types (roster_id, id),
    ADD CONSTRAINT fk_roster_swap_cells_position FOREIGN KEY (roster_id, position_id) REFERENCES roster_positions (roster_id, id);
CREATE UNIQUE INDEX uq_roster_swap_cells_open
    ON roster_swap_cells (roster_id, user_id, work_date, shift_type_id) WHERE is_open;

-- 모임장에게 알린 근무(한 번만)
ALTER TABLE roster_swap_shift_alerts ADD COLUMN shift_type_id UUID;
UPDATE roster_swap_shift_alerts a SET shift_type_id = st.id
  FROM shift_types st WHERE st.roster_id = a.roster_id AND st.rule_id = a.shift_id;
ALTER TABLE roster_swap_shift_alerts DROP CONSTRAINT roster_swap_shift_alerts_pkey;
ALTER TABLE roster_swap_shift_alerts DROP COLUMN shift_id;
ALTER TABLE roster_swap_shift_alerts
    ALTER COLUMN shift_type_id SET NOT NULL,
    ADD PRIMARY KEY (roster_id, user_id, work_date, shift_type_id),
    ADD CONSTRAINT fk_roster_swap_shift_alerts_shift FOREIGN KEY (roster_id, shift_type_id) REFERENCES shift_types (roster_id, id);

-- ============================================================ 5. 계산 결과 JSON 안의 id
-- 칸 목록의 shiftId·positionId를 그 근무표의 새 UUID 글로. 차례와 다른 칸은 그대로다. 고아는 0절이 이미 막았다.
CREATE FUNCTION pg_temp.redesign_a_remap(cells JSONB, roster UUID) RETURNS JSONB LANGUAGE sql STABLE AS $$
    SELECT COALESCE(jsonb_agg(
               c || jsonb_build_object('shiftId', st.id::text)
                 || CASE WHEN c ->> 'positionId' IS NULL THEN '{}'::jsonb
                         ELSE jsonb_build_object('positionId', p.id::text) END
               ORDER BY o), '[]'::jsonb)
      FROM jsonb_array_elements(cells) WITH ORDINALITY AS e(c, o)
      LEFT JOIN shift_types st ON st.roster_id = roster AND st.rule_id = c ->> 'shiftId'
      LEFT JOIN roster_positions p ON p.roster_id = roster AND p.rule_id = c ->> 'positionId'
$$;

UPDATE roster_candidates SET assignments = pg_temp.redesign_a_remap(assignments, roster_id);
UPDATE roster_candidates SET previous_assignments = pg_temp.redesign_a_remap(previous_assignments, roster_id)
 WHERE jsonb_typeof(previous_assignments) = 'array';
UPDATE roster_solve_runs SET shortages = pg_temp.redesign_a_remap(shortages, roster_id)
 WHERE jsonb_typeof(shortages) = 'array';

DROP FUNCTION pg_temp.redesign_a_remap(JSONB, UUID);

-- ============================================================ 6. 규칙 덩어리 칸 지우기
ALTER TABLE rosters DROP COLUMN rules, DROP COLUMN rules_version;

-- ============================================================ 7. 옮긴 뒤 수 맞대기 · JSON 안 id 확인
DO $$
DECLARE
    bad TEXT;
BEGIN
    WITH after_counts (what, after) AS (
        SELECT 'personal shift types', COUNT(*) FROM shift_types WHERE category_id IS NOT NULL
        UNION ALL SELECT 'roster shift types', COUNT(*) FROM shift_types WHERE roster_id IS NOT NULL
        UNION ALL SELECT 'roster positions', COUNT(*) FROM roster_positions
        UNION ALL SELECT 'roster base demands', COUNT(*) FROM roster_base_demands
        UNION ALL SELECT 'roster conditions', COUNT(*) FROM roster_conditions
        UNION ALL SELECT 'roster pairs', COUNT(*) FROM roster_pairs
        UNION ALL SELECT 'roster member positions', COUNT(*) FROM roster_member_positions
        UNION ALL SELECT 'rosters', COUNT(*) FROM rosters
        UNION ALL SELECT 'day demands', COUNT(*) FROM roster_day_demands
        UNION ALL SELECT 'day demands with position', COUNT(*) FROM roster_day_demands WHERE position_id IS NOT NULL
        UNION ALL SELECT 'assignments', COUNT(*) FROM roster_assignments
        UNION ALL SELECT 'assignments with position', COUNT(*) FROM roster_assignments WHERE position_id IS NOT NULL
        UNION ALL SELECT 'request days with shift', COUNT(*) FROM roster_request_days WHERE shift_type_id IS NOT NULL
        UNION ALL SELECT 'asks', COUNT(*) FROM roster_asks
        UNION ALL SELECT 'asks with position', COUNT(*) FROM roster_asks WHERE position_id IS NOT NULL
        UNION ALL SELECT 'swap cells', COUNT(*) FROM roster_swap_cells
        UNION ALL SELECT 'swap cells with position', COUNT(*) FROM roster_swap_cells WHERE position_id IS NOT NULL
        UNION ALL SELECT 'swap shift alerts', COUNT(*) FROM roster_swap_shift_alerts
        UNION ALL SELECT 'candidate cells', COALESCE(SUM(jsonb_array_length(assignments)), 0) FROM roster_candidates
        UNION ALL SELECT 'undo cells', COALESCE(SUM(jsonb_array_length(previous_assignments)), 0)
                    FROM roster_candidates WHERE jsonb_typeof(previous_assignments) = 'array'
        UNION ALL SELECT 'shortage cells', COALESCE(SUM(jsonb_array_length(shortages)), 0)
                    FROM roster_solve_runs WHERE jsonb_typeof(shortages) = 'array')
    SELECT string_agg(c.what || ' ' || c.before || ' -> ' || COALESCE(a.after::text, 'missing'), '; ') INTO bad
      FROM redesign_a_counts c LEFT JOIN after_counts a ON a.what = c.what
     WHERE a.after IS DISTINCT FROM c.before;
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'redesign A counts differ before/after: %', bad;
    END IF;

    -- JSON 안의 칸이 모두 그 근무표의 시간대·포지션을 가리키나(positionId가 있던 칸만 포지션을 본다).
    WITH cells AS (
        SELECT 'candidates' AS source, d.roster_id, c FROM roster_candidates d, jsonb_array_elements(d.assignments) c
        UNION ALL
        SELECT 'undo', d.roster_id, c FROM roster_candidates d, jsonb_array_elements(d.previous_assignments) c
         WHERE jsonb_typeof(d.previous_assignments) = 'array'
        UNION ALL
        SELECT 'shortages', r.roster_id, c FROM roster_solve_runs r, jsonb_array_elements(r.shortages) c
         WHERE jsonb_typeof(r.shortages) = 'array')
    SELECT string_agg(source || ' ' || roster_id, '; ') INTO bad
      FROM cells
     WHERE NOT EXISTS (SELECT 1 FROM shift_types st WHERE st.roster_id = cells.roster_id AND st.id::text = c ->> 'shiftId')
        OR (c ->> 'positionId' IS NOT NULL
            AND NOT EXISTS (SELECT 1 FROM roster_positions p WHERE p.roster_id = cells.roster_id AND p.id::text = c ->> 'positionId'));
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'redesign A left JSON cells that do not point to their roster rows: %', bad;
    END IF;
END $$;

DROP TABLE redesign_a_counts;
