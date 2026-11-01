-- 옮기기 전 판(재설계 전 스키마 = ProdShapeWorld.SCHEMA_VERSION) 점검 — 운영 사본 연습 ④ before(04-check.sh)가 돈다. invariants.sql은 통합 가지의
-- 끝(옮긴 뒤) 판이라 옮기기 전 사본에서 돌 수 없다. 이 파일은 고치지 않는다(옮기기 전 운영 모양은 바뀌지 않는다) — 0이 아닌 점검이 있으면 그
-- 갈래의 마이그레이션이 멈출 데이터라 먼저 정리한다. 시험: ShiftTypesAndRosterRulesMigrationTest가 기준 버전에 고정 데이터를 넣은 직후 0줄을 본다.
--
-- 점검 조회문(설계 14절 L2, 7절 ①~⑧의 지금 스키마판). 하나하나가 "규칙을 어긴 줄"을 돌려준다 — 시험 끝·운영 사본·배포 직후 모두 0줄이어야 한다.
--
-- 모양: "-- check: <이름>" 줄로 시작하는 덩어리 하나가 점검 하나다. 바로 아래 "-- why:" 줄들이 무엇을 지키는지, 끝의 SELECT 한 문장이 점검이다.
--       ProdShapeChecks(java)가 이 모양으로 읽고, scripts/prod-rehearsal/04-check.sh가 psql로 그대로 돌린다.
-- 재설계 PR이 새 표를 만들면 해당 점검을 새 표 판으로 바꿔 끼운다(이름은 그대로 두고 why에 무엇이 바뀌었는지 적는다).
-- 바꿔 끼울 짝: ①②→schedule_shifts·team_schedules, ③→team_schedules, ④→roster_cells, ⑤→schedule_shifts 트리거, ⑥→shift_types 이력,
--              ⑦→roster_swap_cells(is_open 없음), ⑧→team_members.left_at.

-- check: personal_shift_one_alive_per_day
-- why: ⑤ 같은 날 같은 근무 시간대의 살아 있는 개인 근무는 하나(지금은 ux_schedules_shift_day가 지킨다 — 재설계는 제약 트리거로).
SELECT shift_type_id, shift_date, COUNT(*) AS alive
  FROM schedules
 WHERE deleted_at IS NULL AND shift_type_id IS NOT NULL
 GROUP BY shift_type_id, shift_date
HAVING COUNT(*) > 1;

-- check: roster_published_cell_one_per_day
-- why: ⑤ 근무표 게시본의 한 칸(사람×날×근무)은 한 줄. 지금은 uq_roster_assignments_cell(차수 포함)이 지킨다 — 재설계는
--      roster_cells의 UNIQUE … WHERE retired_at IS NULL로.
SELECT a.roster_id, a.user_id, a.work_date, a.shift_id, COUNT(*) AS cells
  FROM roster_assignments a
  JOIN rosters r ON r.id = a.roster_id AND a.revision = r.published_revision
 GROUP BY a.roster_id, a.user_id, a.work_date, a.shift_id
HAVING COUNT(*) > 1;

-- check: shift_row_in_shift_category
-- why: ① 근무 칸(shift_code)이 있는 일정은 개인 일정이고 그 종류의 성격이 근무(SHIFT)다(#537). 모임 일정에는 근무 칸이 없다.
SELECT s.id
  FROM schedules s
  LEFT JOIN schedule_categories c ON c.id = s.category_id
 WHERE s.shift_code IS NOT NULL
   AND (s.team_id IS NOT NULL OR s.deleted_team_id IS NOT NULL OR c.type IS DISTINCT FROM 'SHIFT');

-- check: shift_category_schedule_has_shift_row
-- why: ② 성격이 근무인 종류의 살아 있는 일정은 근무 칸이 있다. 어긋나면 재설계가 근무 곁 줄을 만들 값이 없다.
SELECT s.id
  FROM schedules s
  JOIN schedule_categories c ON c.id = s.category_id
 WHERE s.deleted_at IS NULL AND c.type = 'SHIFT' AND s.shift_code IS NULL;

-- check: team_schedule_has_no_category_or_color
-- why: ③ 모임 일정(지금 모임이든 완전히 지운 모임이든)에는 종류·색이 없다. CHECK는 team_id가 있을 때만 막는다.
SELECT id
  FROM schedules
 WHERE (team_id IS NOT NULL OR deleted_team_id IS NOT NULL)
   AND (category_id IS NOT NULL OR color IS NOT NULL);

-- check: roster_schedule_is_linked_by_its_roster
-- why: ④ 살아 있는 근무표 일정은 그 근무표의 어느 차수 칸이든 하나가 가리킨다(retired로 옮길 칸이 있어야 한다).
SELECT s.id
  FROM schedules s
 WHERE s.roster_id IS NOT NULL AND s.deleted_at IS NULL
   AND NOT EXISTS (SELECT 1 FROM roster_assignments a WHERE a.schedule_id = s.id AND a.roster_id = s.roster_id);

-- check: roster_cell_points_to_its_roster_schedule
-- why: ④ 칸이 가리키는 일정은 같은 근무표의 일정이다.
SELECT a.id
  FROM roster_assignments a
  JOIN schedules s ON s.id = a.schedule_id
 WHERE s.roster_id IS DISTINCT FROM a.roster_id;

-- check: roster_shift_and_position_ids_known
-- why: 설계 12절 대응표 — 근무표에 딸린 표가 쓰는 근무 id·포지션 id는 그 근무표 rules에 있다. 지금 코드는 모르는 id를 조용히 건너뛰지만
--      재설계 마이그레이션은 고아가 있으면 멈춘다. 운영 사본에서 0이 아니면 그 PR 전에 정리할 데이터다. 표 칸만이 아니라 JSON 안의 id
--      (대안 칸 assignments·되돌리기 사진 previous_assignments·rules의 기본 인원 demand)도 본다 — 옮길 때 같은 대응표를 지난다.
WITH shift_ids AS (
    SELECT r.id AS roster_id, s ->> 'id' AS shift_id FROM rosters r, jsonb_array_elements(r.rules -> 'shifts') s),
     position_ids AS (
    SELECT r.id AS roster_id, p ->> 'id' AS position_id FROM rosters r, jsonb_array_elements(r.rules -> 'positions') p),
     used AS (
    SELECT 'assignments' AS source, roster_id, shift_id, position_id FROM roster_assignments
    UNION ALL SELECT 'day_demands', roster_id, shift_id, position_id FROM roster_day_demands
    UNION ALL SELECT 'request_days', roster_id, shift_id, NULL FROM roster_request_days WHERE shift_id IS NOT NULL
    UNION ALL SELECT 'asks', roster_id, shift_id, position_id FROM roster_asks
    UNION ALL SELECT 'swap_cells', roster_id, shift_id, position_id FROM roster_swap_cells
    UNION ALL SELECT 'swap_shift_alerts', roster_id, shift_id, NULL FROM roster_swap_shift_alerts
    UNION ALL SELECT 'members', m.roster_id, NULL, p FROM roster_members m, unnest(m.position_ids) p
    UNION ALL SELECT 'candidates', d.roster_id, c ->> 'shiftId', c ->> 'positionId'
                FROM roster_candidates d, jsonb_array_elements(d.assignments) c
    UNION ALL SELECT 'candidate_snapshots', d.roster_id, c ->> 'shiftId', c ->> 'positionId'
                FROM roster_candidates d, jsonb_array_elements(COALESCE(d.previous_assignments, '[]'::jsonb)) c
    UNION ALL SELECT 'rules_demand', r.id, x ->> 'shiftId', x ->> 'positionId'
                FROM rosters r, jsonb_array_elements(COALESCE(r.rules -> 'demand', '[]'::jsonb)) x)
SELECT u.source, u.roster_id, u.shift_id, u.position_id
  FROM used u
 WHERE (u.shift_id IS NOT NULL
        AND NOT EXISTS (SELECT 1 FROM shift_ids k WHERE k.roster_id = u.roster_id AND k.shift_id = u.shift_id))
    OR (u.position_id IS NOT NULL
        AND NOT EXISTS (SELECT 1 FROM position_ids k WHERE k.roster_id = u.roster_id AND k.position_id = u.position_id));

-- check: roster_open_swap_cell_unique
-- why: ⑦ 열린 바꾸기 요청(수락·승인 대기)은 칸마다 하나. 지금은 is_open 부분 유니크가 지키고 재설계는 근무표 잠금 + 이 점검으로 지킨다 —
--      그래서 is_open이 아니라 요청 상태로 센다.
SELECT c.roster_id, c.user_id, c.work_date, c.shift_id, COUNT(*) AS open_requests
  FROM roster_swap_cells c
  JOIN roster_swaps w ON w.id = c.swap_id
 WHERE w.status IN ('PENDING_ACCEPT', 'PENDING_APPROVAL')
 GROUP BY c.roster_id, c.user_id, c.work_date, c.shift_id
HAVING COUNT(*) > 1;

-- check: roster_swap_is_open_matches_status
-- why: ⑦ is_open은 요청 상태의 복사다(설계 5-4에서 지움). 어긋나 있으면 지금의 유니크가 지키는 것과 상태가 말하는 것이 다르다.
SELECT c.swap_id, c.side
  FROM roster_swap_cells c
  JOIN roster_swaps w ON w.id = c.swap_id
 WHERE c.is_open <> (w.status IN ('PENDING_ACCEPT', 'PENDING_APPROVAL'));

-- check: roster_parent_copies_match
-- why: 설계 5-3 — 칸·대안의 roster_id는 부모 줄의 복사다(재설계에서 지움). 어긋난 줄이 있으면 지울 때 어느 쪽이 맞는지 정해야 한다.
SELECT 'swap_cells' AS source, c.swap_id AS id FROM roster_swap_cells c JOIN roster_swaps w ON w.id = c.swap_id WHERE c.roster_id <> w.roster_id
UNION ALL
SELECT 'candidates', d.id FROM roster_candidates d JOIN roster_solve_runs r ON r.id = d.run_id WHERE d.roster_id <> r.roster_id;

-- check: roster_published_status
-- why: rosters.status = PUBLISHED ⇔ published_revision > 0(설계 5-4에서 CHECK로 묶는다). 지운 근무표도 같다.
SELECT id, status, published_revision
  FROM rosters
 WHERE (status = 'PUBLISHED') <> (published_revision > 0);

-- check: team_one_owner
-- why: ⑧ 행이 있는 보이는 모임(운영자가 숨기지 않은 것)은 모임장이 정확히 한 명, 숨긴 모임은 많아야 한 명. 둘 이상은 uq_team_members_owner가 막는다.
--      숨긴 모임의 모임장 탈퇴는 지금 막지 않아 모임장 없는 숨긴 모임이 운영에 있을 수 있다(설계 6절 — 앞으로 막고, 이미 있는 줄은 PR-D가 다룬다).
SELECT t.id, t.moderated_hidden_at IS NOT NULL AS hidden, COUNT(m.user_id) AS owners
  FROM teams t
  LEFT JOIN team_members m ON m.team_id = t.id AND m.role = 'OWNER'
 GROUP BY t.id
HAVING COUNT(m.user_id) > 1
    OR (COUNT(m.user_id) = 0 AND t.moderated_hidden_at IS NULL);

-- check: deleted_team_id_has_no_team_row
-- why: 설계 12절 묘비 — deleted_team_id로 지움 표시된 teams 줄을 만든다. 그 id의 teams 행이 이미 있으면 묘비를 만들 수 없다.
SELECT s.id, s.deleted_team_id
  FROM schedules s
 WHERE s.deleted_team_id IS NOT NULL
   AND EXISTS (SELECT 1 FROM teams t WHERE t.id = s.deleted_team_id);

-- check: owner_copies_match
-- why: 설계 3-2·4-2 — 연장·종료 질문·회차 예외의 user_id는 일정 주인의 복사다(재설계에서 키를 schedule_id 하나로). 어긋난 줄은 옮길 때 사라진다.
SELECT 'shift_overtimes' AS source, o.schedule_id FROM shift_overtimes o JOIN schedules s ON s.id = o.schedule_id WHERE o.user_id <> s.user_id
UNION ALL
SELECT 'shift_overtime_asks', a.schedule_id FROM shift_overtime_asks a JOIN schedules s ON s.id = a.schedule_id WHERE a.user_id <> s.user_id
UNION ALL
SELECT 'occurrence_overrides', v.schedule_id FROM schedule_occurrence_overrides v JOIN schedules s ON s.id = v.schedule_id WHERE v.user_id <> s.user_id;

-- check: schedule_status_is_active
-- why: 설계 3-1 — status 칸을 지운다(늘 ACTIVE, CANCELLED를 쓰는 코드가 없다). 다른 값이 있으면 지우기 전에 뜻을 정해야 한다.
SELECT id, status FROM schedules WHERE status <> 'ACTIVE';

-- check: read_only_is_server_import
-- why: 설계 3-1 — read_only는 schedule_origins.kind = CALENDAR_SERVER로 옮긴다. 출처가 CALENDAR가 아닌데 읽기 전용이면 옮길 자리가 없다.
SELECT id, source FROM schedules WHERE read_only AND source <> 'CALENDAR';

-- check: anniversary_fields_only_on_anniversary_kind
-- why: E 멈춤 미리 보기. 기념일 칸(처음 해·며칠째)은 성격이 정해진 일정이면 기념일일 때만 옮긴다. 옛 코드는 종류를 바꿔도 칸을 지우지 않아
--      생길 수 있다 — 0이 아니면 V20261101_2330이 멈춘다. 값을 어떻게 할지 사용자에게 묻는다.
SELECT s.id
  FROM schedules s
  LEFT JOIN schedule_categories c ON c.id = s.category_id
 WHERE (s.anniversary_since_year IS NOT NULL OR s.milestone_days IS NOT NULL)
   AND COALESCE(s.team_category_type, c.type) <> 'ANNIVERSARY';

-- check: hidden_team_schedule_of_visible_team
-- why: D 멈춤 미리 보기. 숨김 칸이 찍혔는데 모임은 보이는 일정 — 옮기면 모두에게 보인다. 0이 아니면 V20261101_2300이 멈춘다. 운영자가 본다.
SELECT s.id
  FROM schedules s JOIN teams t ON t.id = s.team_id
 WHERE s.team_hidden_at IS NOT NULL AND NOT (t.status = 'PENDING_DELETE' OR t.moderated_hidden_at IS NOT NULL);

-- check: roster_shift_one_alive_per_day
-- why: C 멈춤 미리 보기. 같은 근무표의 같은 근무·같은 날에 한 사람의 살아 있는 일정이 둘 — 떠났다 돌아온 멤버의 이미 시작한 근무가 남은 채
--      다시 게시된 모양. 0이 아니면 V20261101_2100이 멈춘다.
SELECT a.roster_id, a.shift_id, a.work_date, s.user_id, COUNT(DISTINCT s.id) AS alive
  FROM roster_assignments a JOIN schedules s ON s.id = a.schedule_id
 WHERE s.deleted_at IS NULL
 GROUP BY a.roster_id, a.shift_id, a.work_date, s.user_id
HAVING COUNT(DISTINCT s.id) > 1;
