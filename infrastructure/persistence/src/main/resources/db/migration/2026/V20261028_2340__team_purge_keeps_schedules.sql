-- 모임을 완전히 지워도(삭제 대기가 끝난 정리) 그 모임의 일정은 지움 표시로 남긴다(2026-10-28 사용자 결정).
--
-- 지금까지는 schedules.team_id가 teams에 ON DELETE CASCADE라 모임 행을 지우면 모임 일정이 진짜로 지워졌다. 이제 정리가 모임 행을
-- 지우기 전에 그 모임의 살아 있는 일정을 지움 표시(deleted_via = TEAM_DELETED)로 바꾸고, 이미 지운 일정까지 모두 deleted_team_id에
-- 모임 id를 옮겨 적는다. 그다음 모임 행을 지우면 team_id는 비워진다(ON DELETE SET NULL) — 분석은 deleted_team_id로 모임을 잇는다
-- (외래 키 없음: 모임 행은 이미 없다).
--
-- team_id가 빈 채 모임 칸(성격·대상·숨김·넘긴 때·참여자 편집)이 남은 행은 개인 일정처럼 보일 수 있다. 그래서
--   - 모임 칸 제약은 정리된 행(deleted_team_id가 있는 것)에는 걸지 않는다 — 분석을 위해 모임 칸을 그대로 둔다
--   - deleted_team_id는 지운 행에만 있다
--   - 되살리기·지운 일정 목록·동기화 되살리기는 deleted_team_id가 있는 행을 보지 않는다(코드)
-- 모임에 걸린 다른 표(멤버·초대·가입 신청·일정 조율·모임 제안·연동)는 지금처럼 모임과 함께 지워진다. 일정에 걸린 표(참여 답·관심
-- 없음·멤버 줄·수정 기록 등)는 일정 행이 남으니 그대로 남는다.
ALTER TABLE schedules
    ADD COLUMN deleted_team_id UUID,
    DROP CONSTRAINT ck_schedules_deleted_via,
    ADD CONSTRAINT ck_schedules_deleted_via
        CHECK (deleted_via IS NULL OR deleted_via IN ('APP', 'PROPOSAL', 'SYNC', 'TEAM', 'TEAM_DELETED')),
    ADD CONSTRAINT ck_schedules_deleted_team CHECK (deleted_team_id IS NULL OR deleted_at IS NOT NULL),
    DROP CONSTRAINT ck_schedules_team_category_type,
    ADD CONSTRAINT ck_schedules_team_category_type
        CHECK (deleted_team_id IS NOT NULL OR (team_id IS NULL) = (team_category_type IS NULL)),
    DROP CONSTRAINT ck_schedules_team_fields,
    ADD CONSTRAINT ck_schedules_team_fields
        CHECK (deleted_team_id IS NOT NULL OR team_id IS NOT NULL
               OR (team_audience IS NULL AND team_apply_open IS NULL AND team_hidden_at IS NULL)),
    DROP CONSTRAINT ck_schedules_team_handed_over,
    ADD CONSTRAINT ck_schedules_team_handed_over
        CHECK (deleted_team_id IS NOT NULL OR team_id IS NOT NULL OR team_handed_over_at IS NULL),
    DROP CONSTRAINT ck_schedules_team_participants_can_edit,
    ADD CONSTRAINT ck_schedules_team_participants_can_edit
        CHECK (deleted_team_id IS NOT NULL OR (team_id IS NULL) = (team_participants_can_edit IS NULL)),
    DROP CONSTRAINT schedules_team_id_fkey,
    ADD CONSTRAINT schedules_team_id_fkey FOREIGN KEY (team_id) REFERENCES teams (id) ON DELETE SET NULL;

-- 모임 행을 어느 길로 지우든(정리 작업은 먼저 표시한다 — JdbcTeamScheduleRecords#deleteTeam. 손으로 지우기·시험 정리) 같은 규칙이
-- 남게 한다. 행을 지우기 직전에 그 모임의 일정을 지움 표시하고 모임 id를 옮겨 적는다 — 그래야 이어지는 ON DELETE SET NULL이 모임 칸
-- 제약을 넘는다. 새로 지운 일정의 캘린더 이음은 푼다(사람이 지운 것과 같다).
CREATE FUNCTION mark_team_schedules_deleted() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    DELETE FROM calendar_event_links
     WHERE schedule_id IN (SELECT id FROM schedules WHERE team_id = OLD.id AND deleted_at IS NULL);
    UPDATE schedules
       SET deleted_at = COALESCE(deleted_at, NOW()),
           deleted_via = COALESCE(deleted_via, 'TEAM_DELETED'),
           deleted_team_id = team_id,
           version = version + 1,
           updated_at = NOW()
     WHERE team_id = OLD.id;
    RETURN OLD;
END;
$$;

CREATE TRIGGER mark_team_schedules_deleted
    BEFORE DELETE ON teams
    FOR EACH ROW EXECUTE FUNCTION mark_team_schedules_deleted();
