-- 운영 사본 연습 ④ — 갈래별 수 세기(설계 12절 "수 맞대기", 14절 L6). 04-check.sh가 돌린다. 줄마다 "갈래 | 무엇 | 수".
--
-- 이 파일은 옮기기 "전" 수만 센다 — 재설계 전 스키마의 표·칸으로(04-check.sh before). 재설계 PR은 자기 갈래의 옮긴 "뒤" 줄을
-- counts-after.sql에 같은 이름 + " (after)"로 더하고(PR-A부터), 이 파일의 "전" 줄은 빼지 않는다 — 두 결과 파일을 줄끼리 견준다.
-- 수 맞대기는 줄 수가 아니라 뜻이 같은 단위로 센다(예: 근무표 배정은 DISTINCT schedule_id — 설계 12절).

-- ============================================================ A. 근무 시간대·근무표 규칙
SELECT 'A', 'personal shift types (category_shift_types)', COUNT(*) FROM category_shift_types;
SELECT 'A', 'roster shift types in rules JSON', COUNT(*) FROM rosters r, jsonb_array_elements(r.rules -> 'shifts');
SELECT 'A', 'roster positions in rules JSON', COUNT(*) FROM rosters r, jsonb_array_elements(r.rules -> 'positions');
SELECT 'A', 'roster base demands in rules JSON', COUNT(*) FROM rosters r, jsonb_array_elements(r.rules -> 'demand');
SELECT 'A', 'roster conditions in rules JSON', COUNT(*) FROM rosters r, jsonb_array_elements(r.rules -> 'conditions');
SELECT 'A', 'roster pairs in rules JSON', COUNT(*) FROM rosters r, jsonb_array_elements(r.rules -> 'pairs');
SELECT 'A', 'roster member position ids', COUNT(*) FROM roster_members m, unnest(m.position_ids);
SELECT 'A', 'roster day demands', COUNT(*) FROM roster_day_demands;

-- ============================================================ B. 근무표 배정
SELECT 'B', 'rosters (all / deleted)', COUNT(*) || ' / ' || COUNT(*) FILTER (WHERE deleted_at IS NOT NULL) FROM rosters;
SELECT 'B', 'published cells (revision = published_revision)', COUNT(*)
  FROM roster_assignments a JOIN rosters r ON r.id = a.roster_id WHERE a.revision = r.published_revision;
-- 다듬기 칸은 지운 근무표 것과 살아 있는 근무표 것을 갈라 센다 — 재설계는 지운 근무표의 다듬기를 옮기지 않을 수 있어 뜻이 다르다.
SELECT 'B', 'draft cells (revision = published_revision + 1) alive roster / deleted roster',
       COUNT(*) FILTER (WHERE r.deleted_at IS NULL) || ' / ' || COUNT(*) FILTER (WHERE r.deleted_at IS NOT NULL)
  FROM roster_assignments a JOIN rosters r ON r.id = a.roster_id WHERE a.revision = r.published_revision + 1;
SELECT 'B', 'older revision cells', COUNT(*)
  FROM roster_assignments a JOIN rosters r ON r.id = a.roster_id WHERE a.revision < r.published_revision;
SELECT 'B', 'distinct linked schedules (→ roster_cells incl. retired)', COUNT(DISTINCT schedule_id)
  FROM roster_assignments WHERE schedule_id IS NOT NULL;
SELECT 'B', 'linked schedules not in the published revision (→ retired)', COUNT(DISTINCT a.schedule_id)
  FROM roster_assignments a JOIN rosters r ON r.id = a.roster_id
 WHERE a.schedule_id IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM roster_assignments p
                    WHERE p.schedule_id = a.schedule_id AND p.revision = r.published_revision);
SELECT 'B', 'cells with swap_id (published / draft)',
       COUNT(*) FILTER (WHERE a.revision = r.published_revision) || ' / ' || COUNT(*) FILTER (WHERE a.revision = r.published_revision + 1)
  FROM roster_assignments a JOIN rosters r ON r.id = a.roster_id WHERE a.swap_id IS NOT NULL;
SELECT 'B', 'candidates / candidate cells', COUNT(*) || ' / ' || COALESCE(SUM(jsonb_array_length(assignments)), 0) FROM roster_candidates;
SELECT 'B', 'undo snapshots / snapshot cells', COUNT(*) || ' / ' || COALESCE(SUM(jsonb_array_length(previous_assignments)), 0)
  FROM roster_candidates WHERE previous_assignments IS NOT NULL;
SELECT 'B', 'swaps by status', string_agg(status || '=' || n, ', ' ORDER BY status)
  FROM (SELECT status, COUNT(*) AS n FROM roster_swaps GROUP BY status) s;
SELECT 'B', 'swap cells (open / closed)', COUNT(*) FILTER (WHERE is_open) || ' / ' || COUNT(*) FILTER (WHERE NOT is_open) FROM roster_swap_cells;
SELECT 'B', 'roster members (active / left)', COUNT(*) FILTER (WHERE left_at IS NULL) || ' / ' || COUNT(*) FILTER (WHERE left_at IS NOT NULL)
  FROM roster_members;
SELECT 'B', 'request days (current / re-sent)', COUNT(*) FILTER (WHERE deleted_at IS NULL) || ' / ' || COUNT(*) FILTER (WHERE deleted_at IS NOT NULL)
  FROM roster_request_days;
SELECT 'B', 'asks by status', string_agg(status || '=' || n, ', ' ORDER BY status)
  FROM (SELECT status, COUNT(*) AS n FROM roster_asks GROUP BY status) s;
SELECT 'B', 'request days kept (current)', COUNT(*) FROM roster_request_days WHERE deleted_at IS NULL;
SELECT 'B', 'solve shortage cells / unavailable people',
       COALESCE(SUM(jsonb_array_length(s.shortages)), 0) || ' / '
       || (SELECT COUNT(*) FROM roster_solve_runs r, jsonb_array_elements(r.shortages) c, jsonb_array_elements(c -> 'unavailableUserIds') u
            WHERE jsonb_typeof(r.shortages) = 'array')
  FROM roster_solve_runs s WHERE jsonb_typeof(s.shortages) = 'array';

-- ============================================================ C. 근무 곁 줄
SELECT 'C', 'personal shifts (alive / deleted)', COUNT(*) FILTER (WHERE deleted_at IS NULL) || ' / ' || COUNT(*) FILTER (WHERE deleted_at IS NOT NULL)
  FROM schedules WHERE shift_code IS NOT NULL;
SELECT 'C', 'personal shifts whose shift type was deleted', COUNT(*) FROM schedules WHERE shift_code IS NOT NULL AND shift_type_id IS NULL;
SELECT 'C', 'roster shifts (alive / deleted)', COUNT(*) FILTER (WHERE deleted_at IS NULL) || ' / ' || COUNT(*) FILTER (WHERE deleted_at IS NOT NULL)
  FROM schedules WHERE roster_id IS NOT NULL;
SELECT 'C', 'roster shifts whose roster is gone (purged team, not shifts after C)', COUNT(*) FROM schedules s
 WHERE s.roster_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM rosters r WHERE r.id = s.roster_id);
SELECT 'C', 'overtimes / end questions', (SELECT COUNT(*) FROM shift_overtimes) || ' / ' || (SELECT COUNT(*) FROM shift_overtime_asks);

-- ============================================================ D. 모임
SELECT 'D', 'teams by status (hidden)', string_agg(status || '=' || n || '(' || h || ')', ', ' ORDER BY status)
  FROM (SELECT status, COUNT(*) AS n, COUNT(*) FILTER (WHERE moderated_hidden_at IS NOT NULL) AS h FROM teams GROUP BY status) s;
SELECT 'D', 'purged team ids (deleted_team_id without teams row → tombstones)', COUNT(DISTINCT s.deleted_team_id)
  FROM schedules s WHERE s.deleted_team_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM teams t WHERE t.id = s.deleted_team_id);
SELECT 'D', 'team schedules (alive / deleted, incl. purged teams)',
       COUNT(*) FILTER (WHERE deleted_at IS NULL) || ' / ' || COUNT(*) FILTER (WHERE deleted_at IS NOT NULL)
  FROM schedules WHERE team_id IS NOT NULL OR deleted_team_id IS NOT NULL;
SELECT 'D', 'team schedules handed over', COUNT(*) FROM schedules WHERE team_handed_over_at IS NOT NULL;
SELECT 'D', 'team schedules hidden with their team', COUNT(*) FROM schedules WHERE team_hidden_at IS NOT NULL;
SELECT 'D', 'shared schedules with last edit but no history (→ EDITED backfill)', COUNT(*)
  FROM schedules s WHERE s.updated_by IS NOT NULL AND NOT EXISTS (SELECT 1 FROM schedule_edit_history h WHERE h.schedule_id = s.id);
SELECT 'D', 'team members / owners', COUNT(*) || ' / ' || COUNT(*) FILTER (WHERE role = 'OWNER') FROM team_members;
SELECT 'D', 'invites / join requests / denials',
       (SELECT COUNT(*) FROM team_invites) || ' / ' || (SELECT COUNT(*) FROM team_join_requests) || ' / ' || (SELECT COUNT(*) FROM team_invite_denials);
SELECT 'D', 'time polls / poll members', (SELECT COUNT(*) FROM team_time_polls) || ' / ' || (SELECT COUNT(*) FROM team_time_poll_members);

-- ============================================================ E. 일정 성격·출처
SELECT 'E', 'schedules (alive / deleted)', COUNT(*) FILTER (WHERE deleted_at IS NULL) || ' / ' || COUNT(*) FILTER (WHERE deleted_at IS NOT NULL)
  FROM schedules;
SELECT 'E', 'origin AI / CALENDAR(device) / CALENDAR(server, read_only) / MANUAL',
       COUNT(*) FILTER (WHERE source = 'AI') || ' / ' || COUNT(*) FILTER (WHERE source = 'CALENDAR' AND NOT read_only) || ' / '
       || COUNT(*) FILTER (WHERE source = 'CALENDAR' AND read_only) || ' / ' || COUNT(*) FILTER (WHERE source = 'MANUAL')
  FROM schedules;
SELECT 'E', 'messenger origin (room)', COUNT(*) FROM schedules WHERE source_room_id IS NOT NULL;
SELECT 'E', 'anniversaries (since_year or milestones)', COUNT(*) FROM schedules WHERE anniversary_since_year IS NOT NULL OR milestone_days IS NOT NULL;
SELECT 'E', 'steps done (one-off) / step checks / orphan step checks',
       (SELECT COUNT(*) FROM schedule_steps WHERE done_at IS NOT NULL) || ' / ' || (SELECT COUNT(*) FROM schedule_step_checks) || ' / '
       || (SELECT COUNT(*) FROM schedule_step_checks k WHERE NOT EXISTS (SELECT 1 FROM schedule_steps p WHERE p.id = k.step_id));
SELECT 'E', 'completions / member checks', (SELECT COUNT(*) FROM schedule_completions) || ' / ' || (SELECT COUNT(*) FROM schedule_member_checks);
SELECT 'E', 'occurrence overrides', COUNT(*) FROM schedule_occurrence_overrides;
SELECT 'E', 'schedules by category type', string_agg(t || '=' || n, ', ' ORDER BY t)
  FROM (SELECT COALESCE(s.team_category_type, c.type, 'NONE') AS t, COUNT(*) AS n
          FROM schedules s LEFT JOIN schedule_categories c ON c.id = s.category_id GROUP BY 1) x;
