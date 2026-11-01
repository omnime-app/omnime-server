-- 재설계 PR-C: 근무 곁 줄 — 개인·모임 근무의 판정과 값을 한 곳으로(설계: 모임·근무표·일정 재설계 2026-11-01 4-1·4-2·5-2·7절·12절 ③·13절).
--
-- schedule_shifts       "이 일정은 근무다" = 이 줄이 있다. 개인 근무와 근무표(모임) 근무 모두 한 줄씩 갖는다. 개인/모임은 시간대의 소속
--                       (shift_types.category_id / roster_id)으로 안다 — 따로 적지 않는다.
--   schedule_id         일정을 진짜로 지우면 함께 지워진다(CASCADE). 지움 표시로는 남는다(되살리면 돌아온다).
--   shift_type_id       가리키는 시간대. 지우는 길이 없다(RESTRICT) — 개인 시간대는 지움 표시, 근무표 시간대는 근무표와 함께만 간다.
--   shift_type_revision 개인 근무가 넣을 때 본 시간대의 revision. 값(약칭·이름·색·휴게·시각)은 ShiftTypeValues.at(id, revision) 한 곳에서
--                       읽는다 — revision이 지금과 같으면 shift_types, 아니면 shift_type_history. 근무표 시간대는 고정이라 비어 있다.
--   shift_date          근무 날 = 시작 시각을 일정의 시간대로 읽은 날(밤 근무는 시작 날). 개인 근무는 시각을 고칠 때 저장소가 다시 맞추고,
--                       근무표 근무는 게시본 칸의 날이다.
-- 같은 날 같은 시간대    살아 있는 근무는 사람마다 (시간대, 날) 하나. 부분 유니크(ux_schedules_shift_day)는 지움 표시가 다른 표에 있어 걸 수
--                       없으므로 제약 트리거(지연 검사)가 지킨다 — schedule_shifts에 넣거나 시간대·날을 바꿀 때, 그리고 일정이 되살아나거나
--                       주인이 바뀔 때. 사람(일정 주인)까지 열쇠인 까닭: 근무표 시간대는 멤버 모두가 함께 쓴다(같은 날 오픈에 둘이 들 수
--                       있다). 개인 시간대는 종류(곧 사람)에 딸려 있어 지금의 (시간대, 날) 유니크와 같다. 코드는 그 시간대 줄을 잠그고
--                       먼저 확인한다(ShiftDayLock) — 409 문구는 거기서, 트리거 예외도 ShiftDayConflict가 409로 바꾼다.
-- shift_types           값을 모르는 칸(시각·휴게)은 소속 없는 지운 줄에만 비어 있을 수 있다 — 아래 3에서 만드는, 시간대를 지운 개인 근무의
--                       복사값으로 만든 지움 표시 줄. 지금 시각·휴게는 그 근무에 복사된 적이 없다.
-- schedules.team_category_type  근무표 게시가 만든 모임 일정의 성격 PLAIN → SHIFT(모임 곁 표는 PR-D). 앱 응답의 성격은 지금처럼 PLAIN이다
--                       (저장소가 읽을 때 바꾼다).
-- shift_overtimes · shift_overtime_asks  열쇠를 schedule_id 하나로. user_id는 일정 주인의 복사였다 — 읽기는 일정 주인 기준이다.
-- 지우는 것             schedules.shift_type_id·shift_code·shift_name·shift_color·shift_date·shift_break_minutes·roster_id와 그 제약·색인
--                       (ux_schedules_shift_day·idx_schedules_shift_end·idx_schedules_roster·ck_schedules_personal_shift·
--                       ck_schedules_shift_break_minutes·ck_schedules_roster_team). "근무표 일정"은 roster_cells.schedule_id(빠진 칸 포함)로 읽는다.
--
-- 옮기기: 개인 근무(지운 일정 포함) → revision은 복사값과 같은 시간대 값의 것(지금 값 → 지금 revision, 이력 값 → 그 revision). 어느 쪽과도
--         다르면 그 값으로 이력 줄을 만들어 가리킨다(값 보존). 시간대를 지워 id 없이 복사값만 남은 근무는 그 값으로 소속 없는 지움 표시
--         시간대를 만든다. 근무표 근무 = 게시본 칸(빠진 칸 포함)이 가리키는 일정. 완전히 지운 모임의 근무(근무표 행이 없어 칸도 없다)는
--         근무가 아니게 된다(이미 지움 표시이고 되살리지 않는다).
-- 멈춤: 읽던 모양과 다른 줄(근무 칸과 근무표 칸을 함께 가진 일정, 남의 종류 시간대를 가리킨 근무, 칸이 없는 근무표 일정, 근무 날이 시작
--       날과 다른 근무표 일정, 연장·질문의 (schedule_id) 중복 또는 주인과 다른 user_id 등), 옮기기 전후 수·값이 어긋남 — 예외로 멈춘다
--       (이 파일 전체가 한 트랜잭션이라 아무것도 바뀌지 않는다).

-- ============================================================ 0. 옮기기 전 확인
DO $$
DECLARE
    bad TEXT;
BEGIN
    -- 개인 근무 칸과 근무표가 함께인 일정은 없다(개인 근무는 개인 일정이다).
    SELECT string_agg(s.id::text, ', ') INTO bad
      FROM schedules s
     WHERE s.shift_code IS NOT NULL
       AND (s.roster_id IS NOT NULL OR s.team_id IS NOT NULL OR s.deleted_team_id IS NOT NULL
            OR EXISTS (SELECT 1 FROM roster_cells c WHERE c.schedule_id = s.id));
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'personal shifts that are also team or roster schedules: %', bad;
    END IF;

    -- 개인 근무가 가리키는 시간대는 그 주인의 근무 종류 시간대다(근무표 시간대·남의 종류·소속 없는 줄이 아니다).
    SELECT string_agg(s.id::text, ', ') INTO bad
      FROM schedules s
      JOIN shift_types st ON st.id = s.shift_type_id
      LEFT JOIN schedule_categories c ON c.id = st.category_id
     WHERE st.roster_id IS NOT NULL OR c.user_id IS DISTINCT FROM s.user_id;
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'personal shifts pointing to a shift type that is not their owner''s: %', bad;
    END IF;

    -- 이름 없는 복사값, 시간대가 있는데 휴게 복사값이 빈 근무는 지금 코드가 만들지 않는다(V20261101_0649가 채웠다).
    SELECT string_agg(id::text, ', ') INTO bad
      FROM schedules
     WHERE shift_code IS NOT NULL AND (shift_name IS NULL OR (shift_type_id IS NOT NULL AND shift_break_minutes IS NULL));
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'personal shifts with copied values the shift types cannot hold: %', bad;
    END IF;

    -- 근무표가 있는 근무표 일정은 게시본 칸(빠진 칸 포함)이 가리킨다 — 칸이 없으면 근무 줄을 만들 시간대를 모른다. 근무표 행이 없는 것은
    -- 완전히 지운 모임의 근무다(지움 표시, 되살리지 않음).
    SELECT string_agg(s.id::text, ', ') INTO bad
      FROM schedules s
     WHERE s.roster_id IS NOT NULL
       AND EXISTS (SELECT 1 FROM rosters r WHERE r.id = s.roster_id)
       AND NOT EXISTS (SELECT 1 FROM roster_cells c WHERE c.schedule_id = s.id AND c.roster_id = s.roster_id);
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'roster schedules without a roster cell: %', bad;
    END IF;
    SELECT string_agg(s.id::text, ', ') INTO bad
      FROM schedules s
     WHERE s.roster_id IS NOT NULL AND s.deleted_at IS NULL AND NOT EXISTS (SELECT 1 FROM rosters r WHERE r.id = s.roster_id);
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'live roster schedules whose roster is gone: %', bad;
    END IF;

    -- 칸이 가리키는 일정은 그 근무표의 모임 일정(성격 PLAIN)이고, 근무 날은 시작 시각을 일정의 시간대로 읽은 날이다.
    SELECT string_agg(c.schedule_id::text, ', ') INTO bad
      FROM roster_cells c
      JOIN schedules s ON s.id = c.schedule_id
     WHERE s.roster_id IS DISTINCT FROM c.roster_id
        OR s.team_category_type IS DISTINCT FROM 'PLAIN'
        OR (s.start_at AT TIME ZONE s.timezone)::date <> c.work_date;
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'roster cells whose schedule is not a plain team schedule of that roster on that day: %', bad;
    END IF;

    -- 연장·종료 질문의 열쇠를 schedule_id 하나로 줄인다 — 한 일정에 두 줄이거나, user_id가 일정 주인이 아니면(주인을 넘길 때 지운다) 멈춘다.
    SELECT string_agg(x.what || ' ' || x.schedule_id, ', ') INTO bad FROM (
        SELECT 'overtime' AS what, schedule_id FROM shift_overtimes GROUP BY schedule_id HAVING COUNT(*) > 1
        UNION ALL
        SELECT 'ask', schedule_id FROM shift_overtime_asks GROUP BY schedule_id HAVING COUNT(*) > 1
        UNION ALL
        SELECT 'overtime of someone else', o.schedule_id
          FROM shift_overtimes o JOIN schedules s ON s.id = o.schedule_id WHERE o.user_id <> s.user_id
        UNION ALL
        SELECT 'ask of someone else', a.schedule_id
          FROM shift_overtime_asks a JOIN schedules s ON s.id = a.schedule_id WHERE a.user_id <> s.user_id) x;
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'shift overtime keys cannot shrink to the schedule (duplicate or not the owner): %', bad;
    END IF;
END $$;

-- 옮기기 전 값(끝에서 맞댄다). 개인 근무는 복사값을 그대로, 근무표 근무는 칸을 그대로.
CREATE TEMPORARY TABLE redesign_c_personal AS
SELECT id AS schedule_id, user_id, shift_type_id, shift_code, shift_name, shift_color, shift_break_minutes, shift_date,
       deleted_at IS NOT NULL AS deleted
  FROM schedules
 WHERE shift_code IS NOT NULL;
CREATE TEMPORARY TABLE redesign_c_roster AS
SELECT c.schedule_id, c.roster_id, c.shift_type_id, c.work_date
  FROM roster_cells c
 WHERE c.schedule_id IS NOT NULL;
CREATE TEMPORARY TABLE redesign_c_counts (what TEXT PRIMARY KEY, before BIGINT NOT NULL);
INSERT INTO redesign_c_counts (what, before)
SELECT 'personal shifts', COUNT(*) FROM redesign_c_personal
UNION ALL SELECT 'personal shifts alive', COUNT(*) FROM redesign_c_personal WHERE NOT deleted
UNION ALL SELECT 'personal shifts with a shift type', COUNT(*) FROM redesign_c_personal WHERE shift_type_id IS NOT NULL
UNION ALL SELECT 'roster shifts', COUNT(*) FROM redesign_c_roster
UNION ALL SELECT 'roster shifts alive', COUNT(*) FROM redesign_c_roster r JOIN schedules s ON s.id = r.schedule_id
                                         WHERE s.deleted_at IS NULL
UNION ALL SELECT 'overtimes', COUNT(*) FROM shift_overtimes
UNION ALL SELECT 'overtime asks', COUNT(*) FROM shift_overtime_asks
UNION ALL SELECT 'shift type history', COUNT(*) FROM shift_type_history
UNION ALL SELECT 'shift types', COUNT(*) FROM shift_types;

-- ============================================================ 1. 근무 곁 줄
CREATE TABLE schedule_shifts (
    schedule_id         UUID PRIMARY KEY REFERENCES schedules (id) ON DELETE CASCADE,
    shift_type_id       UUID NOT NULL REFERENCES shift_types (id) ON DELETE RESTRICT,
    shift_type_revision INT CONSTRAINT ck_schedule_shifts_revision CHECK (shift_type_revision >= 1),
    shift_date          DATE NOT NULL
);

-- 같은 날 같은 시간대 확인(트리거·ShiftDayLock)과 시간대를 가리키는 근무 찾기가 쓴다.
CREATE INDEX idx_schedule_shifts_type_day ON schedule_shifts (shift_type_id, shift_date);

-- 값을 모르는 칸은 소속 없는 지운 줄에만 비어 있을 수 있다(복사값으로 만든 줄).
ALTER TABLE shift_types
    ALTER COLUMN start_time DROP NOT NULL,
    ALTER COLUMN end_time DROP NOT NULL,
    ALTER COLUMN break_minutes DROP NOT NULL,
    ADD CONSTRAINT ck_shift_types_values_known CHECK (
        (start_time IS NOT NULL AND end_time IS NOT NULL AND break_minutes IS NOT NULL)
        OR (category_id IS NULL AND roster_id IS NULL AND deleted_at IS NOT NULL));

-- ============================================================ 2. 개인 근무 — 시간대가 있는 근무
-- 복사값이 지금 값과도 이력 값과도 다르면 그 값을 이력 줄로 만든다. 새 이력 revision은 지금 revision부터 차례로 붙이고 지금 revision을 그만큼
-- 올린다(이력은 늘 지금보다 앞 revision). 시각·야간은 복사된 적이 없어 지금 시간대의 것이다.
CREATE TEMPORARY TABLE redesign_c_variants AS
SELECT v.shift_type_id, v.code, v.name, v.color, v.break_minutes, v.first_seen,
       st.revision + (ROW_NUMBER() OVER (PARTITION BY v.shift_type_id ORDER BY v.first_seen, v.code, v.name) - 1)::int AS revision
  FROM (SELECT p.shift_type_id, p.shift_code AS code, p.shift_name AS name, p.shift_color AS color,
               p.shift_break_minutes AS break_minutes, MIN(s.created_at) AS first_seen
          FROM redesign_c_personal p
          JOIN schedules s ON s.id = p.schedule_id
          JOIN shift_types st ON st.id = p.shift_type_id
         WHERE (p.shift_code, p.shift_name, p.shift_color, p.shift_break_minutes)
               IS DISTINCT FROM (st.code, st.name, st.color, st.break_minutes)
           AND NOT EXISTS (SELECT 1 FROM shift_type_history h
                            WHERE h.shift_type_id = p.shift_type_id
                              AND (h.code, h.name, h.color, h.break_minutes)
                                  IS NOT DISTINCT FROM (p.shift_code, p.shift_name, p.shift_color, p.shift_break_minutes))
         GROUP BY 1, 2, 3, 4, 5) v
  JOIN shift_types st ON st.id = v.shift_type_id;

INSERT INTO shift_type_history (shift_type_id, revision, name, code, start_time, end_time, break_minutes, night, color,
                                valid_from, valid_to)
SELECT v.shift_type_id, v.revision, v.name, v.code, st.start_time, st.end_time, v.break_minutes, st.night, v.color,
       LEAST(v.first_seen, now()), now()
  FROM redesign_c_variants v JOIN shift_types st ON st.id = v.shift_type_id;

UPDATE shift_types st
   SET revision = st.revision + n.added
  FROM (SELECT shift_type_id, COUNT(*)::int AS added FROM redesign_c_variants GROUP BY shift_type_id) n
 WHERE st.id = n.shift_type_id;

INSERT INTO schedule_shifts (schedule_id, shift_type_id, shift_type_revision, shift_date)
SELECT p.schedule_id, p.shift_type_id,
       CASE
           WHEN (p.shift_code, p.shift_name, p.shift_color, p.shift_break_minutes)
                IS NOT DISTINCT FROM (st.code, st.name, st.color, st.break_minutes) THEN st.revision
           ELSE COALESCE(
                   (SELECT MAX(h.revision) FROM shift_type_history h
                     WHERE h.shift_type_id = p.shift_type_id
                       AND (h.code, h.name, h.color, h.break_minutes)
                           IS NOT DISTINCT FROM (p.shift_code, p.shift_name, p.shift_color, p.shift_break_minutes)),
                   -1)
       END,
       p.shift_date
  FROM redesign_c_personal p
  JOIN shift_types st ON st.id = p.shift_type_id;

-- ============================================================ 3. 개인 근무 — 시간대를 지운 근무(복사값만)
-- 그 값으로 소속 없는 지움 표시 시간대를 만든다. 같은 사람·같은 값이면 한 줄을 함께 가리키되, 같은 날에 둘이 걸리면 줄을 나눈다 — 되살릴 때
-- 같은 날 같은 시간대 규칙에 걸리지 않게(지금은 id가 비어 어느 것과도 겹치지 않았다).
CREATE TEMPORARY TABLE redesign_c_orphans AS
SELECT p.schedule_id, p.user_id, p.shift_code, p.shift_name, p.shift_color, p.shift_break_minutes, p.shift_date,
       ROW_NUMBER() OVER (PARTITION BY p.user_id, p.shift_code, p.shift_name, p.shift_color, p.shift_break_minutes, p.shift_date
                          ORDER BY p.schedule_id) AS slot
  FROM redesign_c_personal p
 WHERE p.shift_type_id IS NULL;

CREATE TEMPORARY TABLE redesign_c_tombstones AS
SELECT gen_random_uuid() AS id, g.user_id, g.shift_code, g.shift_name, g.shift_color, g.shift_break_minutes, g.slot, g.first_seen
  FROM (SELECT o.user_id, o.shift_code, o.shift_name, o.shift_color, o.shift_break_minutes, o.slot,
               MIN(s.created_at) AS first_seen
          FROM redesign_c_orphans o JOIN schedules s ON s.id = o.schedule_id
         GROUP BY 1, 2, 3, 4, 5, 6) g;

INSERT INTO shift_types (id, category_id, roster_id, rule_id, name, code, start_time, end_time, break_minutes, night, color,
                         sort_order, revision, created_at, updated_at, deleted_at)
SELECT t.id, NULL, NULL, NULL, t.shift_name, t.shift_code, NULL, NULL, t.shift_break_minutes, FALSE, t.shift_color, 0, 1,
       t.first_seen, now(), now()
  FROM redesign_c_tombstones t;

INSERT INTO schedule_shifts (schedule_id, shift_type_id, shift_type_revision, shift_date)
SELECT o.schedule_id, t.id, 1, o.shift_date
  FROM redesign_c_orphans o
  JOIN redesign_c_tombstones t
    ON t.user_id = o.user_id AND t.shift_code = o.shift_code AND t.shift_name = o.shift_name
   AND t.shift_color IS NOT DISTINCT FROM o.shift_color
   AND t.shift_break_minutes IS NOT DISTINCT FROM o.shift_break_minutes AND t.slot = o.slot;

-- ============================================================ 4. 근무표 근무
INSERT INTO schedule_shifts (schedule_id, shift_type_id, shift_type_revision, shift_date)
SELECT r.schedule_id, r.shift_type_id, NULL, r.work_date
  FROM redesign_c_roster r;

ALTER TABLE schedules DROP CONSTRAINT schedules_team_category_type_check;
ALTER TABLE schedules ADD CONSTRAINT schedules_team_category_type_check
    CHECK (team_category_type IN ('PLAIN', 'TODO', 'CHALLENGE', 'ANNIVERSARY', 'ITINERARY', 'SHIFT'));
UPDATE schedules s SET team_category_type = 'SHIFT'
  FROM redesign_c_roster r
 WHERE s.id = r.schedule_id;

-- ============================================================ 5. 연장·종료 질문 — 열쇠는 schedule_id 하나
ALTER TABLE shift_overtimes DROP CONSTRAINT pk_shift_overtimes;
DROP INDEX idx_shift_overtimes_user;
ALTER TABLE shift_overtimes DROP COLUMN user_id;
ALTER TABLE shift_overtimes ADD CONSTRAINT pk_shift_overtimes PRIMARY KEY (schedule_id);

ALTER TABLE shift_overtime_asks DROP CONSTRAINT pk_shift_overtime_asks;
DROP INDEX idx_shift_overtime_asks_user;
ALTER TABLE shift_overtime_asks DROP COLUMN user_id;
ALTER TABLE shift_overtime_asks ADD CONSTRAINT pk_shift_overtime_asks PRIMARY KEY (schedule_id);

-- ============================================================ 6. 수·값 맞대기
DO $$
DECLARE
    bad TEXT;
BEGIN
    -- 갈래마다 수.
    WITH after_counts AS (
        SELECT 'personal shifts' AS what, COUNT(*) AS after
          FROM schedule_shifts f JOIN shift_types st ON st.id = f.shift_type_id WHERE st.roster_id IS NULL
        UNION ALL SELECT 'personal shifts alive', COUNT(*)
          FROM schedule_shifts f JOIN shift_types st ON st.id = f.shift_type_id JOIN schedules s ON s.id = f.schedule_id
         WHERE st.roster_id IS NULL AND s.deleted_at IS NULL
        UNION ALL SELECT 'personal shifts with a shift type', COUNT(*)
          FROM schedule_shifts f JOIN shift_types st ON st.id = f.shift_type_id
         WHERE st.roster_id IS NULL AND NOT EXISTS (SELECT 1 FROM redesign_c_tombstones t WHERE t.id = f.shift_type_id)
        UNION ALL SELECT 'roster shifts', COUNT(*)
          FROM schedule_shifts f JOIN shift_types st ON st.id = f.shift_type_id WHERE st.roster_id IS NOT NULL
        UNION ALL SELECT 'roster shifts alive', COUNT(*)
          FROM schedule_shifts f JOIN shift_types st ON st.id = f.shift_type_id JOIN schedules s ON s.id = f.schedule_id
         WHERE st.roster_id IS NOT NULL AND s.deleted_at IS NULL
        UNION ALL SELECT 'overtimes', COUNT(*) FROM shift_overtimes
        UNION ALL SELECT 'overtime asks', COUNT(*) FROM shift_overtime_asks
        UNION ALL SELECT 'shift type history', COUNT(*) - (SELECT COUNT(*) FROM redesign_c_variants) FROM shift_type_history
        UNION ALL SELECT 'shift types', COUNT(*) - (SELECT COUNT(*) FROM redesign_c_tombstones) FROM shift_types)
    SELECT string_agg(c.what || ' ' || c.before || ' → ' || COALESCE(a.after::text, '?'), ', ') INTO bad
      FROM redesign_c_counts c LEFT JOIN after_counts a ON a.what = c.what
     WHERE a.after IS DISTINCT FROM c.before;
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'redesign C counts differ before/after: %', bad;
    END IF;

    -- 개인 근무마다 ShiftTypeValues가 읽을 값(revision이 지금이면 지금 줄, 아니면 이력)이 옛 복사값과 같고 근무 날도 같다. 시간대 id는 있던
    -- 근무는 그대로, 없던 근무는 소속 없는 지운 줄이다.
    SELECT string_agg(p.schedule_id::text, ', ') INTO bad
      FROM redesign_c_personal p
      LEFT JOIN schedule_shifts f ON f.schedule_id = p.schedule_id
      LEFT JOIN shift_types st ON st.id = f.shift_type_id
      LEFT JOIN shift_type_history h ON h.shift_type_id = f.shift_type_id AND h.revision = f.shift_type_revision
     WHERE f.schedule_id IS NULL
        OR f.shift_type_revision IS NULL
        OR f.shift_date IS DISTINCT FROM p.shift_date
        OR (p.shift_type_id IS NOT NULL AND f.shift_type_id IS DISTINCT FROM p.shift_type_id)
        OR (p.shift_type_id IS NULL AND NOT (st.category_id IS NULL AND st.roster_id IS NULL AND st.deleted_at IS NOT NULL))
        OR (CASE WHEN f.shift_type_revision = st.revision
                 THEN ROW(st.code, st.name, st.color, st.break_minutes)
                 ELSE ROW(h.code, h.name, h.color, h.break_minutes) END)
           IS DISTINCT FROM ROW(p.shift_code, p.shift_name, p.shift_color, p.shift_break_minutes)
        OR (f.shift_type_revision <> st.revision AND h.shift_type_id IS NULL);
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'redesign C personal shifts read differently after the move: %', bad;
    END IF;

    -- 근무표 근무마다 근무 줄 = 그 칸의 시간대·날, 성격은 SHIFT.
    SELECT string_agg(r.schedule_id::text, ', ') INTO bad
      FROM redesign_c_roster r
      LEFT JOIN schedule_shifts f ON f.schedule_id = r.schedule_id
      LEFT JOIN shift_types st ON st.id = f.shift_type_id
      JOIN schedules s ON s.id = r.schedule_id
     WHERE f.shift_type_id IS DISTINCT FROM r.shift_type_id
        OR f.shift_date IS DISTINCT FROM r.work_date
        OR f.shift_type_revision IS NOT NULL
        OR st.roster_id IS DISTINCT FROM r.roster_id
        OR s.team_category_type IS DISTINCT FROM 'SHIFT';
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'redesign C roster shifts differ from their cells: %', bad;
    END IF;
    SELECT string_agg(id::text, ', ') INTO bad
      FROM schedules s
     WHERE s.team_category_type = 'SHIFT' AND NOT EXISTS (SELECT 1 FROM redesign_c_roster r WHERE r.schedule_id = s.id);
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'redesign C marked schedules as shifts that are not roster shifts: %', bad;
    END IF;

    -- 같은 날 같은 시간대의 살아 있는 근무는 사람마다 하나(아래 트리거가 앞으로 지킨다).
    SELECT string_agg(f.shift_type_id || ' ' || f.shift_date || ' ' || s.user_id, ', ') INTO bad
      FROM schedule_shifts f JOIN schedules s ON s.id = f.schedule_id
     WHERE s.deleted_at IS NULL
     GROUP BY f.shift_type_id, f.shift_date, s.user_id
    HAVING COUNT(*) > 1;
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'redesign C found two live shifts of one shift type on one day: %', bad;
    END IF;
END $$;

-- ============================================================ 7. 옛 칸·제약·색인 지우기
DROP INDEX ux_schedules_shift_day;
DROP INDEX idx_schedules_shift_end;
DROP INDEX idx_schedules_roster;
ALTER TABLE schedules
    DROP CONSTRAINT ck_schedules_shift_break_minutes,
    DROP CONSTRAINT ck_schedules_personal_shift,
    DROP CONSTRAINT ck_schedules_roster_team,
    DROP COLUMN shift_type_id,
    DROP COLUMN shift_code,
    DROP COLUMN shift_name,
    DROP COLUMN shift_color,
    DROP COLUMN shift_date,
    DROP COLUMN shift_break_minutes,
    DROP COLUMN roster_id;

-- 근무 종료 알림(1분 주기)이 "방금 끝난 일정"을 끝 시각 구간으로 찾고 근무 줄로 거른다(설계 4-2, 10절 실측).
CREATE INDEX idx_schedules_live_end ON schedules (end_at) WHERE deleted_at IS NULL AND all_day = FALSE;

-- ============================================================ 8. 같은 날 같은 시간대는 하나 — 제약 트리거(지연 검사)
-- 커밋할 때(또는 SET CONSTRAINTS … IMMEDIATE) 그 일정의 근무가 살아 있으면 같은 사람의 같은 시간대·같은 날 살아 있는 다른 근무가 없는지 본다.
-- 위반은 유니크 위반(23505)으로 올린다 — 저장소(ShiftDayConflict)가 409 SHIFT_ALREADY_EXISTS로 바꾼다.
CREATE FUNCTION schedule_shift_one_per_day() RETURNS trigger
    LANGUAGE plpgsql AS $$
DECLARE
    target UUID;
    mine RECORD;
BEGIN
    IF TG_TABLE_NAME = 'schedule_shifts' THEN
        target := NEW.schedule_id;
    ELSE
        target := NEW.id;
    END IF;
    SELECT f.shift_type_id, f.shift_date, s.user_id INTO mine
      FROM schedule_shifts f JOIN schedules s ON s.id = f.schedule_id
     WHERE f.schedule_id = target AND s.deleted_at IS NULL;
    IF NOT FOUND THEN
        RETURN NULL;
    END IF;
    IF EXISTS (SELECT 1 FROM schedule_shifts o JOIN schedules t ON t.id = o.schedule_id
                WHERE o.shift_type_id = mine.shift_type_id AND o.shift_date = mine.shift_date
                  AND t.user_id = mine.user_id AND t.deleted_at IS NULL AND o.schedule_id <> target) THEN
        RAISE EXCEPTION 'duplicate key value violates unique constraint "schedule_shifts_one_per_day"'
            USING ERRCODE = 'unique_violation',
                  CONSTRAINT = 'schedule_shifts_one_per_day',
                  DETAIL = format('Key (shift_type_id, shift_date, user_id)=(%s, %s, %s) already has a live shift.',
                                  mine.shift_type_id, mine.shift_date, mine.user_id);
    END IF;
    RETURN NULL;
END $$;

CREATE CONSTRAINT TRIGGER schedule_shifts_one_per_day
    AFTER INSERT OR UPDATE OF shift_type_id, shift_date ON schedule_shifts
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION schedule_shift_one_per_day();

CREATE CONSTRAINT TRIGGER schedules_shift_one_per_day
    AFTER UPDATE OF deleted_at, user_id ON schedules
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW
    WHEN (NEW.deleted_at IS NULL AND (OLD.deleted_at IS NOT NULL OR OLD.user_id IS DISTINCT FROM NEW.user_id))
    EXECUTE FUNCTION schedule_shift_one_per_day();

DROP TABLE redesign_c_counts;
DROP TABLE redesign_c_tombstones;
DROP TABLE redesign_c_orphans;
DROP TABLE redesign_c_variants;
DROP TABLE redesign_c_roster;
DROP TABLE redesign_c_personal;
