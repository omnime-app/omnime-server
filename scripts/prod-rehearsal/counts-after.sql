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
       COUNT(*) FILTER (WHERE removed_at IS NULL) || ' / ' || COUNT(*) FILTER (WHERE removed_at IS NOT NULL) FROM roster_members;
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
SELECT 'C', 'team schedules marked SHIFT (= roster shifts linked by a roster cell)', COUNT(*) FROM team_schedules WHERE kind = 'SHIFT';
SELECT 'C', 'shift type history rows made from copied values / tombstone shift types (new)',
       (SELECT COUNT(*) FROM shift_type_history) || ' / '
       || (SELECT COUNT(*) FROM shift_types WHERE category_id IS NULL AND roster_id IS NULL AND start_time IS NULL);

-- ============================================================ D. 모임(V20261101_2300)
-- 모임 수는 옮기기 전 수 + 묘비('purged team ids')다. 멤버·투표 멤버는 옮긴 직후 모두 남은 줄(left_at 없음)이다 — 그 전에 떠난 줄은 진짜로
-- 지워져 되살릴 수 없다.
SELECT 'D', 'teams by status (hidden) (after; + tombstones as PENDING_DELETE)', string_agg(status || '=' || n || '(' || h || ')', ', ' ORDER BY status)
  FROM (SELECT status, COUNT(*) AS n, COUNT(*) FILTER (WHERE moderated_hidden_at IS NOT NULL) AS h FROM teams GROUP BY status) s;
SELECT 'D', 'purged team ids (deleted_team_id without teams row → tombstones) (after)', COUNT(*) FROM teams WHERE deleted_at IS NOT NULL;
SELECT 'D', 'team schedules (alive / deleted, incl. purged teams) (after)',
       COUNT(*) FILTER (WHERE s.deleted_at IS NULL) || ' / ' || COUNT(*) FILTER (WHERE s.deleted_at IS NOT NULL)
  FROM team_schedules t JOIN schedules s ON s.id = t.schedule_id;
SELECT 'D', 'team schedules handed over (after)', COUNT(DISTINCT schedule_id) FROM schedule_edit_history WHERE kind = 'HANDED_OVER';
SELECT 'D', 'team schedules hidden with their team (after; by team state)', COUNT(*)
  FROM team_schedules t JOIN teams m ON m.id = t.team_id
 WHERE m.status = 'PENDING_DELETE' OR m.deleted_at IS NOT NULL OR m.moderated_hidden_at IS NOT NULL;
SELECT 'D', 'team members / owners (after)', COUNT(*) || ' / ' || COUNT(*) FILTER (WHERE role = 'OWNER') FROM team_members WHERE left_at IS NULL;
SELECT 'D', 'invites / join requests / denials (after)',
       (SELECT COUNT(*) FROM team_invites) || ' / ' || (SELECT COUNT(*) FROM team_join_requests) || ' / ' || (SELECT COUNT(*) FROM team_invite_denials);
SELECT 'D', 'team schedule invites by scope (new)', string_agg(scope || '=' || n, ', ' ORDER BY scope)
  FROM (SELECT scope, COUNT(*) AS n FROM team_schedule_invites GROUP BY scope) s;
SELECT 'D', 'time polls / poll members (after)',
       (SELECT COUNT(*) FROM team_time_polls) || ' / ' || (SELECT COUNT(*) FROM team_time_poll_members WHERE left_at IS NULL);
SELECT 'D', 'invite history / left members / left poll members (new, 0 right after the migration)',
       (SELECT COUNT(*) FROM team_invite_history) || ' / ' || (SELECT COUNT(*) FROM team_members WHERE left_at IS NOT NULL) || ' / '
       || (SELECT COUNT(*) FROM team_time_poll_members WHERE left_at IS NOT NULL);
SELECT 'D', 'ownerless hidden teams (owner withdrew before PR-D; kept)', COUNT(*) FROM teams t
 WHERE t.deleted_at IS NULL AND t.moderated_hidden_at IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM team_members m WHERE m.team_id = t.id AND m.role = 'OWNER' AND m.left_at IS NULL);

-- ============================================================ E. 일정 성격·출처(V20261101_2330)
-- 출처는 schedule_origins.kind(줄 없음 = MANUAL). 단계 체크는 옮기기 전 '반복 없는 일정의 done_at + 반복 일정의 체크(고아·반복 없는 일정의 다른 날 체크
-- 뺌)' — 고아 수는 옮기기 전 줄의 셋째 값이다. 체크는 사람마다 체크 + 완료 기록(주인 줄, 사람마다 체크에 이미 있으면 하나).
SELECT 'E', 'schedules (alive / deleted) (after)', COUNT(*) FILTER (WHERE deleted_at IS NULL) || ' / ' || COUNT(*) FILTER (WHERE deleted_at IS NOT NULL)
  FROM schedules;
SELECT 'E', 'origin AI / CALENDAR(device) / CALENDAR(server, read_only) / MANUAL (after)',
       (SELECT COUNT(*) FROM schedule_origins WHERE kind = 'AI') || ' / '
       || (SELECT COUNT(*) FROM schedule_origins WHERE kind = 'CALENDAR_DEVICE') || ' / '
       || (SELECT COUNT(*) FROM schedule_origins WHERE kind = 'CALENDAR_SERVER') || ' / '
       || (SELECT COUNT(*) FROM schedules s WHERE NOT EXISTS (SELECT 1 FROM schedule_origins o WHERE o.schedule_id = s.id));
SELECT 'E', 'messenger origin (room) (after)', COUNT(*) FROM schedule_origins WHERE room_id IS NOT NULL;
SELECT 'E', 'anniversaries (since_year or milestones) (after)', COUNT(*) FROM schedule_anniversaries;
SELECT 'E', 'step checks: one-off on the start day / recurring (new layout)',
       COUNT(*) FILTER (WHERE COALESCE(s.recurrence_rule, 'NONE') = 'NONE') || ' / '
       || COUNT(*) FILTER (WHERE COALESCE(s.recurrence_rule, 'NONE') <> 'NONE')
  FROM schedule_step_checks k JOIN schedules s ON s.id = k.schedule_id;
SELECT 'E', 'checks: completions as owner rows + member checks (new table)', COUNT(*) FROM schedule_checks;
SELECT 'E', 'occurrence overrides (after)', COUNT(*) FROM schedule_occurrence_overrides;
SELECT 'E', 'last edit markers (EDITED without changes; new)', COUNT(*) FROM schedule_edit_history
 WHERE kind = 'EDITED' AND changes_enc IS NULL;
SELECT 'E', 'schedules by kind (team kind or category type; roster shifts are SHIFT since D)', string_agg(t || '=' || n, ', ' ORDER BY t)
  FROM (SELECT COALESCE(ts.kind, c.type, 'NONE') AS t, COUNT(*) AS n
          FROM schedules s LEFT JOIN team_schedules ts ON ts.schedule_id = s.id
          LEFT JOIN schedule_categories c ON c.id = s.category_id GROUP BY 1) x;

-- ============================================================ F. 근무표 짝(V20261104_2247, 임시 멤버 서버 2)
-- 임시 멤버 서버 2(V20261104_2247): 짝은 근무 멤버 번호이고 근무 멤버가 아닌 사람이 든 짝은 지웠다 — A의 짝 수가 before보다 그만큼 적을 수 있다
-- (지운 수는 마이그레이션 NOTICE). 지금은 외래 키가 근무 멤버만 받는다.
SELECT 'F', 'roster pairs whose person is not a roster member (always 0)', COUNT(*) FROM roster_pairs p
 WHERE NOT EXISTS (SELECT 1 FROM roster_members m WHERE m.roster_id = p.roster_id AND m.member_id = p.first_member_id)
    OR NOT EXISTS (SELECT 1 FROM roster_members m WHERE m.roster_id = p.roster_id AND m.member_id = p.second_member_id);
