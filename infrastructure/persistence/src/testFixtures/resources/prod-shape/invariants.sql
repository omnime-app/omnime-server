-- 점검 조회문(설계 14절 L2, 7절 ①~⑧의 지금 스키마판). 하나하나가 "규칙을 어긴 줄"을 돌려준다 — 시험 끝·운영 사본·배포 직후 모두 0줄이어야 한다.
--
-- 모양: "-- check: <이름>" 줄로 시작하는 덩어리 하나가 점검 하나다. 바로 아래 "-- why:" 줄들이 무엇을 지키는지, 끝의 SELECT 한 문장이 점검이다.
--       ProdShapeChecks(java)가 이 모양으로 읽고, scripts/prod-rehearsal/04-check.sh가 psql로 그대로 돌린다.
-- 재설계 PR이 새 표를 만들면 해당 점검을 새 표 판으로 바꿔 끼운다(이름은 그대로 두고 why에 무엇이 바뀌었는지 적는다).
-- 바꿔 끼울 짝: ①②→schedule_shifts·team_schedules, ③→team_schedules, ④→roster_cells, ⑤→schedule_shifts 트리거, ⑥→shift_types 이력,
--              ⑦→roster_swap_cells(is_open 없음), ⑧→team_members.left_at.
-- PR-B가 지운 점검: roster_swap_is_open_matches_status(is_open 칸이 없다), roster_parent_copies_match(부모 복사 칸이 없다 — 같은 근무표인지는
--                   roster_shift_and_position_ids_known이 부모를 거쳐 본다). 옮기기 전 판(invariants-baseline.sql)에는 남는다.
-- PR-C가 바꾼 점검: ①②④⑤를 근무 곁 줄(schedule_shifts) 판으로, ⑥ shift_revision_known을 더했다. owner_copies_match에서 연장·종료 질문을
--                   뺐다(user_id 칸이 없다 — 열쇠가 schedule_id 하나).
-- PR-D가 바꾼 점검: ①②③을 모임 곁 줄(team_schedules) 판으로, ⑧ team_one_owner를 남은 멤버 줄(left_at)·지우지 않은 모임 판으로.
--                   deleted_team_id_has_no_team_row를 지웠다(칸이 없다 — 이미 지운 모임은 묘비 teams 줄로 옮겼다). 더한 점검: 지운 모임의 일정은
--                   모두 지움 표시(deleted_team_schedules_are_deleted), 지운 모임은 이름·사진·초대 해시가 비어 있음(deleted_team_is_cleared),
--                   근무표 근무만 누구에게 줄이 없음(team_schedule_invite_matches_kind).
-- 근무 멤버 번호(11-04)가 바꾼 점검: roster_published_cell_one_per_day를 member_id 판으로. 더한 점검: 근무 멤버는 회원·임시 중 하나
--                   (roster_member_has_one_kind).
-- PR-E가 바꾼 점검: read_only_is_server_import를 출처 곁 줄(schedule_origins) 판으로. 지운 점검: owner_copies_match(회차 예외의 user_id 칸이
--                   없다), schedule_status_is_active(status 칸이 없다). 더한 점검: 기념일 곁 줄은 성격이 기념일인 일정만
--                   (anniversary_row_in_anniversary_kind), 반복 없는 일정의 단계 체크는 시작 날(one_off_step_check_on_start_day).

-- check: personal_shift_one_alive_per_day
-- why: ⑤ 같은 날 같은 근무 시간대의 살아 있는 근무는 사람마다 하나. PR-C: 근무 곁 줄(schedule_shifts) — 개인·근무표 근무 모두. 제약 트리거
--      schedule_shifts_one_per_day(지연 검사)가 지킨다. 근무표 시간대는 멤버가 함께 쓰므로 사람(일정 주인)까지 열쇠다.
SELECT f.shift_type_id, f.shift_date, s.user_id, COUNT(*) AS alive
  FROM schedule_shifts f
  JOIN schedules s ON s.id = f.schedule_id
 WHERE s.deleted_at IS NULL
 GROUP BY f.shift_type_id, f.shift_date, s.user_id
HAVING COUNT(*) > 1;

-- check: roster_published_cell_one_per_day
-- why: ⑤ 근무표 게시본의 한 칸(사람×날×근무)은 한 줄. PR-B: roster_cells의 지금 칸(retired_at 없음)끼리 — uq_roster_cells_live가 지킨다.
--      빠진 칸(retired)은 같은 열쇠가 여럿일 수 있다(지난날의 바뀐 칸이 일정마다 하나). 근무 멤버 번호(11-04): 사람은 member_id다.
SELECT c.roster_id, c.member_id, c.work_date, c.shift_type_id, COUNT(*) AS cells
  FROM roster_cells c
 WHERE c.retired_at IS NULL
 GROUP BY c.roster_id, c.member_id, c.work_date, c.shift_type_id
HAVING COUNT(*) > 1;

-- check: roster_member_has_one_kind
-- why: 근무 멤버 번호(11-04, 임시 멤버 서버 1) — 근무 멤버 줄마다 회원 줄(roster_member_accounts)이나 임시 멤버 줄(roster_member_guests) 중
--      정확히 하나. 두 곁 표가 따로라 DB 제약으로는 못 막고, 멤버를 넣는 코드·회원 전환이 한 트랜잭션에서 지킨다.
SELECT k.roster_id, k.member_id, k.kinds
  FROM (SELECT m.roster_id, m.member_id,
               (SELECT COUNT(*) FROM roster_member_accounts a WHERE a.roster_id = m.roster_id AND a.member_id = m.member_id)
             + (SELECT COUNT(*) FROM roster_member_guests g WHERE g.roster_id = m.roster_id AND g.member_id = m.member_id) AS kinds
          FROM roster_members m) k
 WHERE k.kinds <> 1;

-- check: shift_row_in_shift_category
-- why: ① 근무 줄이 있는 일정은 성격이 근무(SHIFT)다(#537) — 개인 근무는 그 종류의 성격, 근무표 근무는 모임 일정의 성격. 지운 일정도 본다
--      (되살리면 그대로 돌아온다). PR-C: schedule_shifts. PR-D: 모임 일정의 성격은 모임 곁 줄(team_schedules.kind).
SELECT f.schedule_id
  FROM schedule_shifts f
  JOIN schedules s ON s.id = f.schedule_id
  LEFT JOIN team_schedules t ON t.schedule_id = s.id
  LEFT JOIN schedule_categories c ON c.id = s.category_id
 WHERE COALESCE(t.kind, c.type) IS DISTINCT FROM 'SHIFT';

-- check: shift_category_schedule_has_shift_row
-- why: ② 성격이 근무인 살아 있는 일정(개인 근무 종류의 일정·근무표가 만든 모임 일정)은 근무 줄이 있다. PR-C: schedule_shifts.
--      PR-D: team_schedules.kind.
SELECT s.id
  FROM schedules s
  LEFT JOIN team_schedules t ON t.schedule_id = s.id
  LEFT JOIN schedule_categories c ON c.id = s.category_id
 WHERE s.deleted_at IS NULL AND COALESCE(t.kind, c.type) = 'SHIFT'
   AND NOT EXISTS (SELECT 1 FROM schedule_shifts f WHERE f.schedule_id = s.id);

-- check: team_schedule_has_no_category_or_color
-- why: ③ 모임 일정(지금 모임이든 지운 모임이든, 지운 일정 포함)에는 종류·색이 없다. PR-D: 모임 곁 줄(team_schedules)로 — 표를 건너는 규칙이라
--      CHECK가 없다(ScheduleShape·모임 일정 만들기가 지키고 이 점검이 본다).
SELECT t.schedule_id
  FROM team_schedules t
  JOIN schedules s ON s.id = t.schedule_id
 WHERE s.category_id IS NOT NULL OR s.color IS NOT NULL;

-- check: roster_schedule_is_linked_by_its_roster
-- why: ④ 근무표 시간대를 가리키는 근무 줄은 그 근무표의 게시본 칸(빠진 칸 포함) 하나가 같은 시간대로 가리킨다 — "근무표 일정이라 읽기 전용"을
--      roster_cells.schedule_id로 읽는다. 둘 이상은 uq_roster_cells_schedule이 막는다. PR-C: schedules.roster_id를 지우고 근무 곁 줄로(지운 일정 포함).
SELECT f.schedule_id
  FROM schedule_shifts f
  JOIN shift_types st ON st.id = f.shift_type_id
 WHERE st.roster_id IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM roster_cells c
                    WHERE c.schedule_id = f.schedule_id AND c.roster_id = st.roster_id AND c.shift_type_id = f.shift_type_id);

-- check: roster_cell_points_to_its_roster_schedule
-- why: ④ 칸(빠진 칸 포함)이 가리키는 일정은 근무 줄이 있고 그 시간대가 같은 근무표의 것이다. PR-C: schedule_shifts(설계 7절 ④).
SELECT c.id
  FROM roster_cells c
  LEFT JOIN schedule_shifts f ON f.schedule_id = c.schedule_id
  LEFT JOIN shift_types st ON st.id = f.shift_type_id
 WHERE c.schedule_id IS NOT NULL AND (f.schedule_id IS NULL OR st.roster_id IS DISTINCT FROM c.roster_id);

-- check: shift_revision_known
-- why: ⑥ 근무가 가리키는 revision이 지금 시간대에도 이력에도 없다 — ShiftTypeValues.at이 오류로 드러내는 것을 운영 데이터에서 미리 본다.
--      PR-C에서 더했다. 근무표 시간대는 revision을 적지 않는다(고정).
SELECT f.schedule_id
  FROM schedule_shifts f
  JOIN shift_types st ON st.id = f.shift_type_id
 WHERE f.shift_type_revision IS NOT NULL AND f.shift_type_revision <> st.revision
   AND NOT EXISTS (SELECT 1 FROM shift_type_history h
                    WHERE h.shift_type_id = f.shift_type_id AND h.revision = f.shift_type_revision);

-- check: roster_shift_and_position_ids_known
-- why: 설계 12절 대응표 — 근무표에 딸린 줄이 가리키는 근무·포지션은 그 근무표의 것이다. roster_id를 제 줄에 가진 표(게시본·다듬기·필요 인원·
--      신청 날·물어보기·알림·멤버 포지션)는 (roster_id, shift_type_id/position_id) 외래 키가 DB에서 막는다. PR-B: 부모 줄을 거쳐야 근무표를 아는
--      표(대안 칸·되돌리기 사진·부족 칸 → 계산, 바꾸기 칸 → 바꾸기)는 외래 키가 id만 건다 — 부모의 근무표와 같은지 여기서 본다(옛
--      roster_parent_copies_match를 합쳤다).
WITH cells AS (
    SELECT 'candidate_cells' AS source, s.roster_id, c.shift_type_id, c.position_id
      FROM roster_candidate_cells c JOIN roster_candidates d ON d.id = c.candidate_id JOIN roster_solve_runs s ON s.id = d.run_id
    UNION ALL
    SELECT 'undo_cells', s.roster_id, c.shift_type_id, c.position_id
      FROM roster_draft_undo_cells c JOIN roster_candidates d ON d.id = c.candidate_id JOIN roster_solve_runs s ON s.id = d.run_id
    UNION ALL
    SELECT 'shortages', s.roster_id, c.shift_type_id, c.position_id
      FROM roster_solve_shortages c JOIN roster_solve_runs s ON s.id = c.run_id
    UNION ALL
    SELECT 'swap_cells', w.roster_id, c.shift_type_id, c.position_id
      FROM roster_swap_cells c JOIN roster_swaps w ON w.id = c.swap_id)
SELECT u.source, u.roster_id, u.shift_type_id, u.position_id
  FROM cells u
  JOIN shift_types st ON st.id = u.shift_type_id
  LEFT JOIN roster_positions p ON p.id = u.position_id
 WHERE st.roster_id IS DISTINCT FROM u.roster_id
    OR (u.position_id IS NOT NULL AND p.roster_id IS DISTINCT FROM u.roster_id);

-- check: roster_open_swap_cell_unique
-- why: ⑦ 열린 바꾸기 요청(수락·승인 대기)은 칸마다 하나. PR-B: is_open 부분 유니크를 지웠다 — 근무표 잠금 안에서 요청하는 쪽(RequestRosterSwap의
--      SHIFT_BUSY)이 지키고 이 점검이 확인한다. 근무표는 요청 줄의 것으로 센다(칸의 roster_id 복사도 지웠다).
SELECT w.roster_id, c.user_id, c.work_date, c.shift_type_id, COUNT(*) AS open_requests
  FROM roster_swap_cells c
  JOIN roster_swaps w ON w.id = c.swap_id
 WHERE w.status IN ('PENDING_ACCEPT', 'PENDING_APPROVAL')
 GROUP BY w.roster_id, c.user_id, c.work_date, c.shift_type_id
HAVING COUNT(*) > 1;

-- check: roster_published_status
-- why: rosters.status = PUBLISHED ⇔ published_revision > 0. 지운 근무표도 같다. PR-B: ck_rosters_published가 DB에서 막는다.
SELECT id, status, published_revision
  FROM rosters
 WHERE (status = 'PUBLISHED') <> (published_revision > 0);

-- check: team_one_owner
-- why: ⑧ 지우지 않은 모임의 남은 멤버 줄(left_at 없음) 중 모임장은 많아야 한 명, 보이는 모임(운영자가 숨기지 않은 것)은 정확히 한 명. 둘 이상은
--      uq_team_members_owner(WHERE left_at IS NULL)가 막는다. PR-D: 지운 모임·묘비(deleted_at)는 뺀다. 숨긴 모임의 모임장 탈퇴는 이제 막는다 —
--      그 전에 운영에 생긴 모임장 없는 숨긴 모임은 그대로 둔다(누구를 모임장으로 세울지는 운영자가 숨김을 풀 때 정한다).
SELECT t.id, t.moderated_hidden_at IS NOT NULL AS hidden, COUNT(m.user_id) AS owners
  FROM teams t
  LEFT JOIN team_members m ON m.team_id = t.id AND m.role = 'OWNER' AND m.left_at IS NULL
 WHERE t.deleted_at IS NULL
 GROUP BY t.id
HAVING COUNT(m.user_id) > 1
    OR (COUNT(m.user_id) = 0 AND t.moderated_hidden_at IS NULL);

-- check: deleted_team_schedules_are_deleted
-- why: 설계 6절 — 모임을 지우면(정리 작업·묘비) 그 모임 일정은 모두 지움 표시(TEAM_DELETED 등)다. 살아 있는 일정이 지운 모임을 가리키면 달력에는
--      숨지만 되살리기·검색·정기 작업 어딘가에 샌다.
SELECT s.id, t.team_id
  FROM team_schedules t
  JOIN teams m ON m.id = t.team_id
  JOIN schedules s ON s.id = t.schedule_id
 WHERE m.deleted_at IS NOT NULL AND s.deleted_at IS NULL;

-- check: deleted_team_is_cleared
-- why: 설계 6절 — 지운 모임은 이름·설명·사진을 비우고(사용자가 쓴 글·올린 것), 초대는 거두고 토큰·코드 해시를 비운다(죽은 모임이 코드를 붙잡지
--      않게, JdbcTeams.inviteCodeTaken).
SELECT t.id
  FROM teams t
 WHERE t.deleted_at IS NOT NULL
   AND (t.name_enc IS NOT NULL OR t.description_enc IS NOT NULL OR t.image_asset_id IS NOT NULL
        OR EXISTS (SELECT 1 FROM team_invites i
                    WHERE i.team_id = t.id AND (i.code_hash IS NOT NULL OR i.token_hash IS NOT NULL OR i.revoked_at IS NULL)));

-- check: team_schedule_invite_matches_kind
-- why: 설계 3-3 — 누구에게 줄(team_schedule_invites)은 근무표 근무(kind SHIFT)에만 없다. 없으면 모임 일정 목록·참여 신청이 대상을 모른다.
SELECT t.schedule_id, t.kind
  FROM team_schedules t
  LEFT JOIN team_schedule_invites i ON i.schedule_id = t.schedule_id
 WHERE (t.kind = 'SHIFT') <> (i.schedule_id IS NULL);

-- check: read_only_is_server_import
-- why: 설계 3-1·3-4 — 읽기 전용(서버가 가져온 일정)은 schedule_origins.kind = CALENDAR_SERVER다. PR-E: 출처 곁 줄에서 해석·메신저 칸은 AI만 갖는다
--      (캘린더 일정의 원본은 캘린더 이음에 있다) — ck_schedule_origins_messenger_is_ai가 DB에서 막는다.
SELECT o.schedule_id, o.kind
  FROM schedule_origins o
 WHERE o.kind <> 'AI'
   AND (o.interpretation_id IS NOT NULL OR o.platform IS NOT NULL OR o.room_id IS NOT NULL OR o.channel_name IS NOT NULL
        OR o.external_message_id IS NOT NULL);

-- check: anniversary_row_in_anniversary_kind
-- why: 설계 7절 ScheduleShape(PR-E) — 기념일 곁 줄(처음 해·며칠째)은 성격이 기념일인 일정에만 있다. 성격이 정해지지 않은 일정(종류 없는 개인
--      일정)은 값을 그대로 둔다. 지운 일정도 본다(되살리면 그대로 돌아온다). 종류 성격 바꾸기·종류 지우기·모임 곁 줄 붙이기가 지킨다.
SELECT a.schedule_id, COALESCE(t.kind, c.type) AS kind
  FROM schedule_anniversaries a
  JOIN schedules s ON s.id = a.schedule_id
  LEFT JOIN team_schedules t ON t.schedule_id = s.id
  LEFT JOIN schedule_categories c ON c.id = s.category_id
 WHERE COALESCE(t.kind, c.type) <> 'ANNIVERSARY';

-- check: one_off_step_check_on_start_day
-- why: 설계 3-2(PR-E) — 하위 작업 체크는 한 곳(schedule_step_checks)이고, 반복 없는 일정의 체크는 시작 날(일정 시간대) 하나다. 시각을 옮기면
--      계열 저장이 체크의 날을 함께 옮긴다(JpaScheduleStepChecks.follow) — 다른 날에 남은 체크는 앱에 보이지 않는다.
SELECT k.schedule_id, k.step_id, k.occurrence_date
  FROM schedule_step_checks k
  JOIN schedules s ON s.id = k.schedule_id
 WHERE COALESCE(s.recurrence_rule, 'NONE') = 'NONE'
   AND k.occurrence_date <> (s.start_at AT TIME ZONE s.timezone)::date;
