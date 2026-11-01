-- 운영 사본 연습 ④ — 옮긴 "뒤" 갈래별 수 세기. 04-check.sh가 이름표가 before가 아니면 이것을 돌린다(before는 counts.sql).
-- 줄마다 "갈래 | 무엇 | 수". 이름은 counts.sql의 같은 뜻 줄과 같게 쓰고 끝에 " (after)"를 붙여 두 결과 파일을 줄끼리 견준다.
-- 옛 칸·표는 옮긴 뒤 없으므로 이 파일은 새 표로만 센다(옮기기 전 사본에서는 돌지 않는다).

-- ============================================================ A. 근무 시간대·근무표 규칙(V20261101_1010)
SELECT 'A', 'personal shift types (category_shift_types) (after)', COUNT(*) FROM shift_types WHERE category_id IS NOT NULL;
SELECT 'A', 'roster shift types in rules JSON (after)', COUNT(*) FROM shift_types WHERE roster_id IS NOT NULL;
SELECT 'A', 'roster positions in rules JSON (after)', COUNT(*) FROM roster_positions;
SELECT 'A', 'roster base demands in rules JSON (after)', COUNT(*) FROM roster_base_demands;
SELECT 'A', 'roster conditions in rules JSON (after)', COUNT(*) FROM roster_conditions;
SELECT 'A', 'roster pairs in rules JSON (after)', COUNT(*) FROM roster_pairs;
SELECT 'A', 'roster member position ids (after)', COUNT(*) FROM roster_member_positions;
SELECT 'A', 'roster day demands (after)', COUNT(*) FROM roster_day_demands;
SELECT 'A', 'shift type history (new, 0 right after the migration)', COUNT(*) FROM shift_type_history;
SELECT 'A', 'roster pairs whose member was already purged (SET NULL)', COUNT(*) FROM roster_pairs
 WHERE first_user_id IS NULL OR second_user_id IS NULL;

-- ============================================================ B. 근무표 배정(V20261101_1500)
SELECT 'B', 'rosters (all / deleted) (after)', COUNT(*) || ' / ' || COUNT(*) FILTER (WHERE deleted_at IS NOT NULL) FROM rosters;
SELECT 'B', 'published cells (revision = published_revision) (after)', COUNT(*) FROM roster_cells WHERE retired_at IS NULL;
SELECT 'B', 'draft cells (revision = published_revision + 1) alive roster / deleted roster (after)',
       COUNT(*) FILTER (WHERE r.deleted_at IS NULL) || ' / ' || COUNT(*) FILTER (WHERE r.deleted_at IS NOT NULL)
  FROM roster_draft_cells d JOIN rosters r ON r.id = d.roster_id;
SELECT 'B', 'distinct linked schedules (→ roster_cells incl. retired) (after)', COUNT(DISTINCT schedule_id) FROM roster_cells;
SELECT 'B', 'linked schedules not in the published revision (→ retired) (after)', COUNT(DISTINCT schedule_id)
  FROM roster_cells WHERE retired_at IS NOT NULL;
SELECT 'B', 'cells with swap_id (published / draft) (after)',
       (SELECT COUNT(*) FROM roster_cells WHERE retired_at IS NULL AND swap_id IS NOT NULL) || ' / '
       || (SELECT COUNT(*) FROM roster_draft_cells WHERE swap_id IS NOT NULL);
SELECT 'B', 'candidates / candidate cells (after)',
       (SELECT COUNT(*) FROM roster_candidates) || ' / ' || (SELECT COUNT(*) FROM roster_candidate_cells);
SELECT 'B', 'undo snapshots / snapshot cells (after)',
       (SELECT COUNT(*) FROM roster_candidates WHERE applied_at IS NOT NULL) || ' / ' || (SELECT COUNT(*) FROM roster_draft_undo_cells);
SELECT 'B', 'swaps by status (after)', string_agg(status || '=' || n, ', ' ORDER BY status)
  FROM (SELECT status, COUNT(*) AS n FROM roster_swaps GROUP BY status) s;
SELECT 'B', 'swap cells (open / closed) (after)',
       COUNT(*) FILTER (WHERE w.status IN ('PENDING_ACCEPT', 'PENDING_APPROVAL')) || ' / '
       || COUNT(*) FILTER (WHERE w.status NOT IN ('PENDING_ACCEPT', 'PENDING_APPROVAL'))
  FROM roster_swap_cells c JOIN roster_swaps w ON w.id = c.swap_id;
SELECT 'B', 'roster members (active / left) (after)',
       COUNT(*) FILTER (WHERE left_at IS NULL) || ' / ' || COUNT(*) FILTER (WHERE left_at IS NOT NULL) FROM roster_members;
SELECT 'B', 'request days kept (current) (after)', COUNT(*) FROM roster_request_days;
SELECT 'B', 'asks by status (after)', string_agg(status || '=' || n, ', ' ORDER BY status)
  FROM (SELECT status, COUNT(*) AS n FROM roster_asks GROUP BY status) s;
SELECT 'B', 'solve shortage cells / unavailable people (after)',
       (SELECT COUNT(*) FROM roster_solve_shortages) || ' / ' || (SELECT COUNT(*) FROM roster_solve_shortage_users);
SELECT 'B', 'retired cells without a schedule (new, 0 right after the migration)', COUNT(*) FROM roster_cells
 WHERE retired_at IS NOT NULL AND schedule_id IS NULL;

-- ============================================================ C. 근무 곁 줄(V20261101_2100)
-- 근무표 근무는 게시본 칸이 가리키는 일정이다 — 옮기기 전 'roster shifts'에서 'roster shifts whose roster is gone'(완전히 지운 모임의 근무)을 뺀 수.
SELECT 'C', 'personal shifts (alive / deleted) (after)',
       COUNT(*) FILTER (WHERE s.deleted_at IS NULL) || ' / ' || COUNT(*) FILTER (WHERE s.deleted_at IS NOT NULL)
  FROM schedule_shifts f JOIN shift_types st ON st.id = f.shift_type_id JOIN schedules s ON s.id = f.schedule_id
 WHERE st.roster_id IS NULL;
SELECT 'C', 'personal shifts whose shift type was deleted (after)', COUNT(*)
  FROM schedule_shifts f JOIN shift_types st ON st.id = f.shift_type_id
 WHERE st.category_id IS NULL AND st.roster_id IS NULL;
SELECT 'C', 'roster shifts linked by a roster cell (alive / deleted; before: roster shifts - roster gone)',
       COUNT(*) FILTER (WHERE s.deleted_at IS NULL) || ' / ' || COUNT(*) FILTER (WHERE s.deleted_at IS NOT NULL)
  FROM schedule_shifts f JOIN shift_types st ON st.id = f.shift_type_id JOIN schedules s ON s.id = f.schedule_id
 WHERE st.roster_id IS NOT NULL;
SELECT 'C', 'overtimes / end questions (after)',
       (SELECT COUNT(*) FROM shift_overtimes) || ' / ' || (SELECT COUNT(*) FROM shift_overtime_asks);
SELECT 'C', 'team schedules marked SHIFT (= roster shifts linked by a roster cell)', COUNT(*) FROM schedules WHERE team_category_type = 'SHIFT';
SELECT 'C', 'shift type history rows made from copied values / tombstone shift types (new)',
       (SELECT COUNT(*) FROM shift_type_history) || ' / '
       || (SELECT COUNT(*) FROM shift_types WHERE category_id IS NULL AND roster_id IS NULL AND start_time IS NULL);
