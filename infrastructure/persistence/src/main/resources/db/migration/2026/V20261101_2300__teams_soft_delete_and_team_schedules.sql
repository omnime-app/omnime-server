-- 재설계 PR-D: 모임 — 지움 표시·모임 일정 곁 표(설계: 모임·근무표·일정 재설계 2026-11-01 3-3·6절·7절·8절·12절 ④·13절).
--
-- teams                  지우지 않는다. 정리 작업(삭제 요청 + 7일)은 deleted_at을 적고 이름·설명·사진을 비운다(name_enc는 지운 모임만 비어
--                        있을 수 있다). purge_at은 지운다 — 삭제 요청 + Team.RESTORE_WINDOW로 셈한다. 딸린 표의 외래 키는 CASCADE → RESTRICT:
--                        실수로 지워지지 않게. 모임을 읽는 곳은 "보이는 모임"(deleted_at IS NULL AND moderated_hidden_at IS NULL) 한 조건으로
--                        거른다(정리 작업만 예외 — 운영자가 숨긴 삭제 대기 모임도 정리된다, 설계 8절).
--   묘비                 이미 완전히 지운 모임(일정에 deleted_team_id만 남음)은 그 id로 지움 표시된 줄을 만든다 — 이름·색·삭제 요청 시각은
--                        모른다(비움). 상태는 삭제 대기, 지운 때는 그 모임 일정이 TEAM_DELETED로 지워진 가장 이른 때.
-- team_schedules         모임 일정의 소속(schedule_id → schedules CASCADE, team_id → teams RESTRICT, 성격 kind, 참여자 편집). 근무표 근무는
--                        kind SHIFT(앱 응답은 PLAIN — 저장소가 읽을 때 바꾼다, PR-C와 같다).
-- team_schedule_invites  누구에게: ALL · SELECTED_OPEN(고른 멤버 + 신청 받음) · SELECTED_CLOSED. 근무표 근무는 줄이 없다.
-- 숨김                   일정마다 찍던 team_hidden_at 대신 모임 상태를 조인한다 — 삭제 대기 · 지움 · 운영자 숨김이면 숨긴 모임 일정이다.
-- 넘김                   team_handed_over_at → schedule_edit_history의 HANDED_OVER 한 줄(고친 사람 = 넘겨받은 주인, 바뀐 칸 없음). 앱의 수정
--                        기록 목록·Omni 도구에는 보이지 않는다.
-- team_members           나가기·내보내기·차단·되살리기 제외는 left_at·left_reason(LEFT·KICKED·BLOCKED·RESTORE_LIMIT). 다시 들어오면 그 줄을
--                        되살린다. 모임장 하나 색인은 남은 줄(left_at IS NULL)만 본다. 지금까지 진짜로 지운 멤버 줄은 되살릴 수 없다 —
--                        이 파일은 지금 있는 줄만 옮긴다(떠난 사람의 흔적은 근무표 멤버의 빠진 때·투표 줄 없음으로만 남아 있다).
-- roster_members         left_at → removed_at(근무표에서 빠진 때), left_reason 지움. "모임을 떠나 빠졌다(TEAM_LEFT)"는 team_members에서 읽는다:
--                        빠진 때보다 앞서 들어와 지금 남은 멤버 줄이 없으면 TEAM_LEFT, 있으면 REMOVED(모임장이 뺐다).
-- team_invites           지금 회차 한 줄. 회차를 바꾸면 바뀌기 직전 회차를 team_invite_history에 쌓는다(이 파일부터 시작 — 지난 회차는 없다).
--                        지운 모임의 초대는 거두고 토큰·코드 해시를 비운다(죽은 모임이 코드를 붙잡지 않게).
-- team_time_poll_members 떠나면 left_at. 집계·묻기는 남은 줄만.
-- 사용자 파기            모임 일정은 넘기거나 지움 표시로 남긴다 — 넘길 사람이 없어 지움 표시로 남는 일정은 주인 칸을 비운다(schedules.user_id는
--                        지운 일정만 비어 있을 수 있다). FK 없던 사용자 id(초대 발급자·신청을 정한 사람·근무표·틀을 만든 사람)와 투표를 만든
--                        사람은 FK SET NULL로. 거절 기록(team_invite_denials)은 그 사람 자신의 기록이라 함께 지운다(CASCADE — 열쇠의 일부라
--                        비울 수 없다).
--
-- 멈춤: 읽던 모양과 다른 줄(정리 시각이 삭제 요청 + 7일이 아님, 모임 칸이 빠진 모임 일정, 모임과 지운 모임을 함께 가진 일정, 지운 모임 id에 모임
--       줄이 있음, 근무표 근무인데 대상이 고른 멤버·신청 꺼짐이 아님, 근무표 멤버의 빠진 까닭이 모임 멤버 줄과 어긋남), 옮기기 전후 수·값이
--       어긋남 — 예외로 멈춘다(한 트랜잭션이라 아무것도 바뀌지 않는다).
-- 알림만: 숨김 칸과 모임 상태가 어긋난 모임 일정(운영자 숨김 해제가 삭제 대기 모임의 일정을 풀던 길) — 옮긴 뒤에는 모임 상태대로 숨는다.

-- ============================================================ 0. 옮기기 전 확인
DO $$
DECLARE
    bad TEXT;
BEGIN
    SELECT string_agg(id::text, ', ') INTO bad
      FROM teams
     WHERE purge_at IS DISTINCT FROM delete_requested_at + interval '7 days';
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'teams whose purge time is not the delete request + 7 days: %', bad;
    END IF;

    SELECT string_agg(id::text, ', ') INTO bad
      FROM schedules
     WHERE (team_id IS NOT NULL OR deleted_team_id IS NOT NULL)
       AND (team_audience IS NULL OR team_apply_open IS NULL OR team_category_type IS NULL
            OR team_participants_can_edit IS NULL);
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'team schedules missing their team fields: %', bad;
    END IF;

    SELECT string_agg(id::text, ', ') INTO bad
      FROM schedules
     WHERE team_id IS NOT NULL AND deleted_team_id IS NOT NULL;
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'schedules with both a team and a purged team: %', bad;
    END IF;

    SELECT string_agg(DISTINCT s.deleted_team_id::text, ', ') INTO bad
      FROM schedules s JOIN teams t ON t.id = s.deleted_team_id;
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'purged team ids that still have a teams row: %', bad;
    END IF;

    SELECT string_agg(id::text, ', ') INTO bad
      FROM schedules
     WHERE team_category_type = 'SHIFT' AND (team_audience <> 'SELECTED' OR team_apply_open);
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'roster shifts that are not for selected members with applications closed: %', bad;
    END IF;

    -- 근무표 멤버의 빠진 까닭은 이제 모임 멤버 줄에서 읽는다 — 읽은 값이 지금 적힌 값과 같아야 한다.
    SELECT string_agg(rm.roster_id || ' ' || rm.user_id || ' ' || rm.left_reason, ', ') INTO bad
      FROM roster_members rm
      JOIN rosters r ON r.id = rm.roster_id
     WHERE rm.left_at IS NOT NULL
       AND (rm.left_reason = 'TEAM_LEFT')
           <> NOT EXISTS (SELECT 1 FROM team_members tm
                           WHERE tm.team_id = r.team_id AND tm.user_id = rm.user_id AND tm.joined_at <= rm.left_at);
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'roster members whose reason does not follow team membership: %', bad;
    END IF;
END $$;

-- 일정의 숨김 칸이 모임 상태와 어긋난 일정 — 옮긴 뒤엔 모임 상태를 따른다. 방향마다 다르게 다룬다.
--   숨겨져 있었는데 모임은 보임 → 옮기면 모두에게 보인다. 운영자가 숨긴 흔적일 수 있어 멈추고 운영자가 먼저 본다.
--   보였는데 모임은 숨김·삭제 대기 → 옮기면 숨는다(설계 의도). id를 남긴다.
DO $$
DECLARE
    bad TEXT;
BEGIN
    SELECT string_agg(s.id::text, ', ') INTO bad
      FROM schedules s JOIN teams t ON t.id = s.team_id
     WHERE s.team_hidden_at IS NOT NULL AND NOT (t.status = 'PENDING_DELETE' OR t.moderated_hidden_at IS NOT NULL);
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'redesign D: hidden team schedules of a visible team would become visible: %', bad;
    END IF;
    SELECT string_agg(s.id::text, ', ') INTO bad
      FROM schedules s JOIN teams t ON t.id = s.team_id
     WHERE s.team_hidden_at IS NULL AND (t.status = 'PENDING_DELETE' OR t.moderated_hidden_at IS NOT NULL);
    IF bad IS NOT NULL THEN
        RAISE NOTICE 'redesign D: team schedules shown although their team is hidden — they are now hidden: %', bad;
    END IF;
END $$;

-- 옮기기 전 값(끝에서 맞댄다).
CREATE TEMPORARY TABLE redesign_d_team_schedules AS
SELECT id AS schedule_id, COALESCE(team_id, deleted_team_id) AS team_id, deleted_team_id IS NOT NULL AS purged_team,
       team_audience, team_apply_open, team_category_type, team_participants_can_edit, team_handed_over_at, user_id,
       deleted_at IS NOT NULL AS deleted
  FROM schedules
 WHERE team_id IS NOT NULL OR deleted_team_id IS NOT NULL;
CREATE TEMPORARY TABLE redesign_d_roster_members AS
SELECT roster_id, user_id, left_at, left_reason FROM roster_members;
CREATE TEMPORARY TABLE redesign_d_counts (what TEXT PRIMARY KEY, before BIGINT NOT NULL);
INSERT INTO redesign_d_counts (what, before)
SELECT 'teams', COUNT(*) FROM teams
UNION ALL SELECT 'purged teams', COUNT(DISTINCT team_id) FROM redesign_d_team_schedules WHERE purged_team
UNION ALL SELECT 'team schedules', COUNT(*) FROM redesign_d_team_schedules
UNION ALL SELECT 'team schedules alive', COUNT(*) FROM redesign_d_team_schedules WHERE NOT deleted
UNION ALL SELECT 'invites ALL', COUNT(*) FROM redesign_d_team_schedules WHERE team_category_type <> 'SHIFT' AND team_audience = 'ALL'
UNION ALL SELECT 'invites SELECTED_OPEN', COUNT(*) FROM redesign_d_team_schedules
                                           WHERE team_category_type <> 'SHIFT' AND team_audience = 'SELECTED' AND team_apply_open
UNION ALL SELECT 'invites SELECTED_CLOSED', COUNT(*) FROM redesign_d_team_schedules
                                             WHERE team_category_type <> 'SHIFT' AND team_audience = 'SELECTED' AND NOT team_apply_open
UNION ALL SELECT 'handed over', COUNT(*) FROM redesign_d_team_schedules WHERE team_handed_over_at IS NOT NULL
UNION ALL SELECT 'edit history', COUNT(*) FROM schedule_edit_history
UNION ALL SELECT 'team members', COUNT(*) FROM team_members
UNION ALL SELECT 'team owners', COUNT(*) FROM team_members WHERE role = 'OWNER'
UNION ALL SELECT 'team invites', COUNT(*) FROM team_invites
UNION ALL SELECT 'join requests', COUNT(*) FROM team_join_requests
UNION ALL SELECT 'invite denials', COUNT(*) FROM team_invite_denials
                                    WHERE EXISTS (SELECT 1 FROM users u WHERE u.id = team_invite_denials.user_id)
UNION ALL SELECT 'time polls', COUNT(*) FROM team_time_polls
UNION ALL SELECT 'time poll members', COUNT(*) FROM team_time_poll_members
UNION ALL SELECT 'time poll cells', COUNT(*) FROM team_time_poll_cells
UNION ALL SELECT 'rosters', COUNT(*) FROM rosters
UNION ALL SELECT 'roster members', COUNT(*) FROM roster_members
UNION ALL SELECT 'roster members removed', COUNT(*) FROM roster_members WHERE left_at IS NOT NULL
UNION ALL SELECT 'roster cells', COUNT(*) FROM roster_cells
UNION ALL SELECT 'roster templates', COUNT(*) FROM roster_templates
UNION ALL SELECT 'schedules', COUNT(*) FROM schedules;

-- ============================================================ 1. teams — 지움 표시
DROP INDEX idx_teams_status_purge;
ALTER TABLE teams
    DROP CONSTRAINT ck_teams_purge_at,
    DROP COLUMN purge_at,
    ADD COLUMN deleted_at TIMESTAMPTZ,
    ALTER COLUMN name_enc DROP NOT NULL,
    ALTER COLUMN color DROP NOT NULL;
-- 지운 모임만 이름·색이 비어 있을 수 있다. 지운 모임은 삭제 대기를 거친 모임이고, 묘비만 삭제 요청 시각을 모른다.
ALTER TABLE teams
    DROP CONSTRAINT ck_teams_delete_requested_at,
    ADD CONSTRAINT ck_teams_delete_requested_at CHECK (
        (status = 'PENDING_DELETE') = (delete_requested_at IS NOT NULL)
        OR (deleted_at IS NOT NULL AND status = 'PENDING_DELETE' AND delete_requested_at IS NULL)),
    ADD CONSTRAINT ck_teams_deleted_status CHECK (deleted_at IS NULL OR status = 'PENDING_DELETE'),
    ADD CONSTRAINT ck_teams_named CHECK (deleted_at IS NOT NULL OR (name_enc IS NOT NULL AND color IS NOT NULL));
-- 정리 작업이 "삭제 요청 + 7일이 지난 지우지 않은 삭제 대기 모임"을 찾는다.
CREATE INDEX idx_teams_status_delete_requested ON teams (status, delete_requested_at) WHERE deleted_at IS NULL;

-- 묘비: 이미 완전히 지운 모임.
INSERT INTO teams (id, name_enc, description_enc, image_asset_id, color, visibility, join_policy, ends_at, end_policy, status,
                   archived_at, delete_requested_at, created_at, updated_at, version, ending_noticed_for, moderated_hidden_at,
                   deleted_at)
SELECT g.team_id, NULL, NULL, NULL, NULL, 'PRIVATE', 'APPROVAL', NULL, NULL, 'PENDING_DELETE', NULL, NULL, g.created, g.gone, 0, NULL,
       NULL, g.gone
  FROM (SELECT s.deleted_team_id AS team_id, MIN(s.created_at) AS created,
               COALESCE(MIN(s.deleted_at) FILTER (WHERE s.deleted_via = 'TEAM_DELETED'), MAX(s.deleted_at)) AS gone
          FROM schedules s
         WHERE s.deleted_team_id IS NOT NULL
         GROUP BY s.deleted_team_id) g;

-- ============================================================ 2. 모임 일정 곁 표
CREATE TABLE team_schedules (
    schedule_id           UUID PRIMARY KEY REFERENCES schedules (id) ON DELETE CASCADE,
    team_id               UUID NOT NULL REFERENCES teams (id) ON DELETE RESTRICT,
    kind                  VARCHAR(16) NOT NULL
        CONSTRAINT ck_team_schedules_kind CHECK (kind IN ('PLAIN', 'TODO', 'CHALLENGE', 'ANNIVERSARY', 'ITINERARY', 'SHIFT')),
    participants_can_edit BOOLEAN NOT NULL
);
CREATE INDEX idx_team_schedules_team ON team_schedules (team_id);

CREATE TABLE team_schedule_invites (
    schedule_id UUID PRIMARY KEY REFERENCES team_schedules (schedule_id) ON DELETE CASCADE,
    scope       VARCHAR(16) NOT NULL
        CONSTRAINT ck_team_schedule_invites_scope CHECK (scope IN ('ALL', 'SELECTED_OPEN', 'SELECTED_CLOSED'))
);

INSERT INTO team_schedules (schedule_id, team_id, kind, participants_can_edit)
SELECT schedule_id, team_id, team_category_type, team_participants_can_edit FROM redesign_d_team_schedules;

INSERT INTO team_schedule_invites (schedule_id, scope)
SELECT schedule_id,
       CASE WHEN team_audience = 'ALL' THEN 'ALL'
            WHEN team_apply_open THEN 'SELECTED_OPEN'
            ELSE 'SELECTED_CLOSED' END
  FROM redesign_d_team_schedules
 WHERE team_category_type <> 'SHIFT';

-- ============================================================ 3. 넘김 → 수정 기록 HANDED_OVER
ALTER TABLE schedule_edit_history
    DROP CONSTRAINT schedule_edit_history_kind_check,
    ADD CONSTRAINT schedule_edit_history_kind_check CHECK (kind IN ('CREATED', 'EDITED', 'HANDED_OVER')),
    ALTER COLUMN changes_enc DROP NOT NULL,
    ADD CONSTRAINT ck_schedule_edit_history_changes CHECK ((kind = 'HANDED_OVER') = (changes_enc IS NULL));

INSERT INTO schedule_edit_history (id, schedule_id, editor_id, kind, changes_enc, created_at)
SELECT gen_random_uuid(), schedule_id, user_id, 'HANDED_OVER', NULL, team_handed_over_at
  FROM redesign_d_team_schedules
 WHERE team_handed_over_at IS NOT NULL;

-- ============================================================ 4. 일정의 옛 모임 칸 지우기
DROP TRIGGER mark_team_schedules_deleted ON teams;
DROP FUNCTION mark_team_schedules_deleted();
ALTER TABLE schedules
    DROP CONSTRAINT ck_schedules_team_all_apply_open,
    DROP CONSTRAINT ck_schedules_team_category_type,
    DROP CONSTRAINT ck_schedules_team_fields,
    DROP CONSTRAINT ck_schedules_team_handed_over,
    DROP CONSTRAINT ck_schedules_team_no_category,
    DROP CONSTRAINT ck_schedules_team_no_color,
    DROP CONSTRAINT ck_schedules_team_participants_can_edit,
    DROP CONSTRAINT ck_schedules_team_required,
    DROP CONSTRAINT schedules_team_audience_check,
    DROP CONSTRAINT schedules_team_category_type_check,
    DROP CONSTRAINT ck_schedules_deleted_team,
    DROP CONSTRAINT schedules_team_id_fkey,
    DROP COLUMN team_id,
    DROP COLUMN team_audience,
    DROP COLUMN team_apply_open,
    DROP COLUMN team_hidden_at,
    DROP COLUMN team_category_type,
    DROP COLUMN team_handed_over_at,
    DROP COLUMN team_participants_can_edit,
    DROP COLUMN deleted_team_id;

-- ============================================================ 5. 모임을 가리키는 외래 키 — CASCADE → RESTRICT
ALTER TABLE team_invites DROP CONSTRAINT team_invites_team_id_fkey,
    ADD CONSTRAINT team_invites_team_id_fkey FOREIGN KEY (team_id) REFERENCES teams (id) ON DELETE RESTRICT;
ALTER TABLE team_members DROP CONSTRAINT team_members_team_id_fkey,
    ADD CONSTRAINT team_members_team_id_fkey FOREIGN KEY (team_id) REFERENCES teams (id) ON DELETE RESTRICT;
ALTER TABLE team_join_requests DROP CONSTRAINT team_join_requests_team_id_fkey,
    ADD CONSTRAINT team_join_requests_team_id_fkey FOREIGN KEY (team_id) REFERENCES teams (id) ON DELETE RESTRICT;
ALTER TABLE team_invite_denials DROP CONSTRAINT team_invite_denials_team_id_fkey,
    ADD CONSTRAINT team_invite_denials_team_id_fkey FOREIGN KEY (team_id) REFERENCES teams (id) ON DELETE RESTRICT;
ALTER TABLE interpretation_jobs DROP CONSTRAINT interpretation_jobs_team_id_fkey,
    ADD CONSTRAINT interpretation_jobs_team_id_fkey FOREIGN KEY (team_id) REFERENCES teams (id) ON DELETE RESTRICT;
ALTER TABLE interpretations DROP CONSTRAINT interpretations_team_id_fkey,
    ADD CONSTRAINT interpretations_team_id_fkey FOREIGN KEY (team_id) REFERENCES teams (id) ON DELETE RESTRICT;
ALTER TABLE interpretations DROP CONSTRAINT interpretations_asked_team_id_fkey,
    ADD CONSTRAINT interpretations_asked_team_id_fkey FOREIGN KEY (asked_team_id) REFERENCES teams (id) ON DELETE RESTRICT;
ALTER TABLE team_time_polls DROP CONSTRAINT team_time_polls_team_id_fkey,
    ADD CONSTRAINT team_time_polls_team_id_fkey FOREIGN KEY (team_id) REFERENCES teams (id) ON DELETE RESTRICT;
ALTER TABLE roster_templates DROP CONSTRAINT roster_templates_team_id_fkey,
    ADD CONSTRAINT roster_templates_team_id_fkey FOREIGN KEY (team_id) REFERENCES teams (id) ON DELETE RESTRICT;
ALTER TABLE rosters DROP CONSTRAINT rosters_team_id_fkey,
    ADD CONSTRAINT rosters_team_id_fkey FOREIGN KEY (team_id) REFERENCES teams (id) ON DELETE RESTRICT;

-- ============================================================ 6. 사용자 파기 — 남의 기록은 SET NULL로 남긴다
-- 이미 파기된 사람을 가리키던 FK 없는 id는 FK가 했을 일(비우기)을 먼저 한다.
CREATE TEMPORARY TABLE redesign_d_cleared (what TEXT PRIMARY KEY, n BIGINT NOT NULL);
WITH c AS (UPDATE team_invites SET issued_by = NULL
            WHERE issued_by IS NOT NULL AND NOT EXISTS (SELECT 1 FROM users u WHERE u.id = issued_by) RETURNING 1)
INSERT INTO redesign_d_cleared SELECT 'team_invites.issued_by', COUNT(*) FROM c;
WITH c AS (UPDATE team_join_requests SET decided_by = NULL
            WHERE decided_by IS NOT NULL AND NOT EXISTS (SELECT 1 FROM users u WHERE u.id = decided_by) RETURNING 1)
INSERT INTO redesign_d_cleared SELECT 'team_join_requests.decided_by', COUNT(*) FROM c;
WITH c AS (UPDATE team_schedule_requests SET decided_by = NULL
            WHERE decided_by IS NOT NULL AND NOT EXISTS (SELECT 1 FROM users u WHERE u.id = decided_by) RETURNING 1)
INSERT INTO redesign_d_cleared SELECT 'team_schedule_requests.decided_by', COUNT(*) FROM c;
WITH c AS (UPDATE rosters SET created_by = NULL
            WHERE created_by IS NOT NULL AND NOT EXISTS (SELECT 1 FROM users u WHERE u.id = created_by) RETURNING 1)
INSERT INTO redesign_d_cleared SELECT 'rosters.created_by', COUNT(*) FROM (SELECT 1 FROM c) x;
WITH c AS (UPDATE roster_templates SET created_by = NULL
            WHERE created_by IS NOT NULL AND NOT EXISTS (SELECT 1 FROM users u WHERE u.id = created_by) RETURNING 1)
INSERT INTO redesign_d_cleared SELECT 'roster_templates.created_by', COUNT(*) FROM c;
WITH c AS (DELETE FROM team_invite_denials d
            WHERE NOT EXISTS (SELECT 1 FROM users u WHERE u.id = d.user_id) RETURNING 1)
INSERT INTO redesign_d_cleared SELECT 'team_invite_denials of purged users', COUNT(*) FROM c;

DO $$
DECLARE
    summary TEXT;
BEGIN
    SELECT string_agg(what || ' ' || n, ', ') INTO summary FROM redesign_d_cleared WHERE n > 0;
    IF summary IS NOT NULL THEN
        RAISE NOTICE 'redesign D cleared ids of users purged before: %', summary;
    END IF;
END $$;

ALTER TABLE team_invites ALTER COLUMN issued_by DROP NOT NULL,
    ADD CONSTRAINT team_invites_issued_by_fkey FOREIGN KEY (issued_by) REFERENCES users (id) ON DELETE SET NULL;
ALTER TABLE team_join_requests
    ADD CONSTRAINT team_join_requests_decided_by_fkey FOREIGN KEY (decided_by) REFERENCES users (id) ON DELETE SET NULL;
ALTER TABLE team_schedule_requests
    ADD CONSTRAINT team_schedule_requests_decided_by_fkey FOREIGN KEY (decided_by) REFERENCES users (id) ON DELETE SET NULL;
ALTER TABLE team_invite_denials
    ADD CONSTRAINT team_invite_denials_user_id_fkey FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE;
ALTER TABLE team_time_polls ALTER COLUMN created_by DROP NOT NULL,
    DROP CONSTRAINT team_time_polls_created_by_fkey,
    ADD CONSTRAINT team_time_polls_created_by_fkey FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE SET NULL;
ALTER TABLE rosters ALTER COLUMN created_by DROP NOT NULL,
    ADD CONSTRAINT rosters_created_by_fkey FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE SET NULL;
ALTER TABLE roster_templates ALTER COLUMN created_by DROP NOT NULL,
    ADD CONSTRAINT roster_templates_created_by_fkey FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE SET NULL;
-- 파기하는 사람이 주인인 모임 일정 중 넘길 사람이 없는 것은 지움 표시로 남기고 주인을 비운다(JdbcWithdrawnUserPurger) — 살아 있는 일정은
-- 늘 주인이 있다.
ALTER TABLE schedules ALTER COLUMN user_id DROP NOT NULL,
    ADD CONSTRAINT ck_schedules_owner CHECK (user_id IS NOT NULL OR deleted_at IS NOT NULL);

-- ============================================================ 7. 모임 멤버 — 지움 표시
ALTER TABLE team_members
    ADD COLUMN left_at TIMESTAMPTZ,
    ADD COLUMN left_reason VARCHAR(16),
    ADD CONSTRAINT ck_team_members_left CHECK ((left_at IS NULL) = (left_reason IS NULL)),
    ADD CONSTRAINT ck_team_members_left_reason CHECK (left_reason IN ('LEFT', 'KICKED', 'BLOCKED', 'RESTORE_LIMIT'));
DROP INDEX uq_team_members_owner;
CREATE UNIQUE INDEX uq_team_members_owner ON team_members (team_id) WHERE role = 'OWNER' AND left_at IS NULL;
DROP INDEX idx_team_members_user;
CREATE INDEX idx_team_members_user ON team_members (user_id) WHERE left_at IS NULL;

-- ============================================================ 8. 근무표 멤버 — 빠진 때만, 까닭은 모임 멤버 줄에서
ALTER TABLE roster_members
    DROP CONSTRAINT ck_roster_members_left_reason,
    DROP CONSTRAINT roster_members_left_reason_check,
    DROP COLUMN left_reason;
ALTER TABLE roster_members RENAME COLUMN left_at TO removed_at;

-- ============================================================ 9. 초대 — 지금 회차 + 이력
ALTER TABLE team_invites
    ALTER COLUMN token_hash DROP NOT NULL,
    ALTER COLUMN code_hash DROP NOT NULL,
    ADD CONSTRAINT ck_team_invites_hashes CHECK (
        (token_hash IS NULL) = (code_hash IS NULL) AND (token_hash IS NOT NULL OR revoked_at IS NOT NULL));
CREATE TABLE team_invite_history (
    team_id    UUID NOT NULL REFERENCES teams (id) ON DELETE RESTRICT,
    generation INT NOT NULL CONSTRAINT ck_team_invite_history_generation CHECK (generation >= 1),
    issued_by  UUID REFERENCES users (id) ON DELETE SET NULL,
    issued_at  TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    PRIMARY KEY (team_id, generation)
);

-- ============================================================ 10. 투표 멤버 — 지움 표시
ALTER TABLE team_time_poll_members ADD COLUMN left_at TIMESTAMPTZ;
DROP INDEX idx_team_time_poll_members_user_pending;
CREATE INDEX idx_team_time_poll_members_user_pending ON team_time_poll_members (user_id)
    WHERE answer = 'PENDING' AND left_at IS NULL;

-- ============================================================ 11. 수·값 맞대기
DO $$
DECLARE
    bad TEXT;
BEGIN
    WITH after_counts AS (
        SELECT 'teams' AS what, COUNT(*) - (SELECT COUNT(DISTINCT team_id) FROM redesign_d_team_schedules WHERE purged_team) AS after
          FROM teams
        UNION ALL SELECT 'purged teams', COUNT(*) FROM teams WHERE deleted_at IS NOT NULL
        UNION ALL SELECT 'team schedules', COUNT(*) FROM team_schedules
        UNION ALL SELECT 'team schedules alive', COUNT(*) FROM team_schedules t JOIN schedules s ON s.id = t.schedule_id
                                                  WHERE s.deleted_at IS NULL
        UNION ALL SELECT 'invites ' || scope, COUNT(*) FROM team_schedule_invites GROUP BY scope
        UNION ALL SELECT 'handed over', COUNT(*) FROM schedule_edit_history WHERE kind = 'HANDED_OVER'
        UNION ALL SELECT 'edit history', COUNT(*) FROM schedule_edit_history WHERE kind <> 'HANDED_OVER'
        UNION ALL SELECT 'team members', COUNT(*) FROM team_members WHERE left_at IS NULL
        UNION ALL SELECT 'team owners', COUNT(*) FROM team_members WHERE role = 'OWNER' AND left_at IS NULL
        UNION ALL SELECT 'team invites', COUNT(*) FROM team_invites
        UNION ALL SELECT 'join requests', COUNT(*) FROM team_join_requests
        UNION ALL SELECT 'invite denials', COUNT(*) FROM team_invite_denials
        UNION ALL SELECT 'time polls', COUNT(*) FROM team_time_polls
        UNION ALL SELECT 'time poll members', COUNT(*) FROM team_time_poll_members WHERE left_at IS NULL
        UNION ALL SELECT 'time poll cells', COUNT(*) FROM team_time_poll_cells
        UNION ALL SELECT 'rosters', COUNT(*) FROM rosters
        UNION ALL SELECT 'roster members', COUNT(*) FROM roster_members
        UNION ALL SELECT 'roster members removed', COUNT(*) FROM roster_members WHERE removed_at IS NOT NULL
        UNION ALL SELECT 'roster cells', COUNT(*) FROM roster_cells
        UNION ALL SELECT 'roster templates', COUNT(*) FROM roster_templates
        UNION ALL SELECT 'schedules', COUNT(*) FROM schedules)
    SELECT string_agg(c.what || ' ' || c.before || ' → ' || COALESCE(a.after::text, '0'), ', ') INTO bad
      FROM redesign_d_counts c LEFT JOIN after_counts a ON a.what = c.what
     WHERE COALESCE(a.after, 0) IS DISTINCT FROM c.before;
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'redesign D counts differ before/after: %', bad;
    END IF;

    -- 모임별 일정 수.
    SELECT string_agg(x.team_id::text, ', ') INTO bad FROM (
        SELECT team_id, COUNT(*) AS n FROM redesign_d_team_schedules GROUP BY team_id
        EXCEPT
        SELECT team_id, COUNT(*) FROM team_schedules GROUP BY team_id) x;
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'redesign D schedules per team differ: %', bad;
    END IF;

    -- 일정마다 곁 줄 = 옛 칸(모임·성격·참여자 편집·누구에게·신청 받기·넘긴 때·주인).
    SELECT string_agg(o.schedule_id::text, ', ') INTO bad
      FROM redesign_d_team_schedules o
      LEFT JOIN team_schedules t ON t.schedule_id = o.schedule_id
      LEFT JOIN team_schedule_invites i ON i.schedule_id = o.schedule_id
      JOIN schedules s ON s.id = o.schedule_id
     WHERE t.team_id IS DISTINCT FROM o.team_id
        OR t.kind IS DISTINCT FROM o.team_category_type
        OR t.participants_can_edit IS DISTINCT FROM o.team_participants_can_edit
        OR (o.team_category_type = 'SHIFT') <> (i.schedule_id IS NULL)
        OR (o.team_category_type <> 'SHIFT'
            AND (CASE i.scope WHEN 'ALL' THEN 'ALL' ELSE 'SELECTED' END) IS DISTINCT FROM o.team_audience::text
            OR (o.team_category_type <> 'SHIFT' AND (i.scope <> 'SELECTED_CLOSED') IS DISTINCT FROM o.team_apply_open))
        OR (SELECT MAX(h.created_at) FROM schedule_edit_history h
             WHERE h.schedule_id = o.schedule_id AND h.kind = 'HANDED_OVER') IS DISTINCT FROM o.team_handed_over_at
        OR s.user_id IS DISTINCT FROM o.user_id
        OR (s.deleted_at IS NOT NULL) <> o.deleted;
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'redesign D team schedules read differently after the move: %', bad;
    END IF;

    -- 지운 모임은 묘비 줄로만 있다.
    SELECT string_agg(id::text, ', ') INTO bad
      FROM teams t
     WHERE t.deleted_at IS NOT NULL
       AND NOT EXISTS (SELECT 1 FROM redesign_d_team_schedules o WHERE o.team_id = t.id AND o.purged_team);
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'redesign D marked teams as deleted that were not purged: %', bad;
    END IF;

    -- 근무표 멤버의 빠진 때·까닭(모임 멤버 줄에서 읽은 것) = 옛 값.
    SELECT string_agg(o.roster_id || ' ' || o.user_id, ', ') INTO bad
      FROM redesign_d_roster_members o
      JOIN rosters r ON r.id = o.roster_id
      LEFT JOIN roster_members m ON m.roster_id = o.roster_id AND m.user_id = o.user_id
     WHERE m.user_id IS NULL
        OR m.removed_at IS DISTINCT FROM o.left_at
        OR (CASE WHEN m.removed_at IS NULL THEN NULL
                 WHEN EXISTS (SELECT 1 FROM team_members tm
                               WHERE tm.team_id = r.team_id AND tm.user_id = m.user_id AND tm.left_at IS NULL
                                 AND tm.joined_at <= m.removed_at) THEN 'REMOVED'
                 ELSE 'TEAM_LEFT' END) IS DISTINCT FROM o.left_reason;
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'redesign D roster members read differently after the move: %', bad;
    END IF;
END $$;

DROP TABLE redesign_d_cleared;
DROP TABLE redesign_d_counts;
DROP TABLE redesign_d_roster_members;
DROP TABLE redesign_d_team_schedules;
