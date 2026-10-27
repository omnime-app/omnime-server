-- 일정을 지우지 않고 "지움" 표시만 한다(기획 plan/2026-10-28 일정 소프트 삭제, 방식 A).
--
-- 지우면 행을 남기고 지운 때·누가·어떻게를 적는다. 행이 남으니 딸린 표의 ON DELETE CASCADE가 돌지 않아 멤버·공유 링크·모임
-- 참여 답·수정 기록·하위 작업·코스·완료·회차 예외·알림이 그대로 남고, 되살리면(deleted_at을 비우면) 같은 id로 전부 돌아온다.
-- 읽는 곳은 모두 deleted_at IS NULL로 거른다(엔티티는 @SQLRestriction, 손으로 쓴 SQL은 하나씩 — 시험이 빠뜨림을 막는다).
-- 기간 없이 남긴다. 진짜로 지우는 것은 탈퇴 정리(users 행을 지우면 CASCADE)와 모임 완전 삭제(teams 행)뿐이다.
--   deleted_at   지운 때. 비어 있으면 살아 있는 일정
--   deleted_by   지운 사람. 서버가 지웠으면(동기화) 비어 있다
--   deleted_via  어떻게 — APP(앱의 삭제) · PROPOSAL(제안 반영) · SYNC(캘린더 동기화) · TEAM(모임을 나가며 넘길 사람이 없음)
--
-- 롤백: 이 칸을 모르는 옛 코드로 되돌리면 지운 일정이 전부 되살아나 보인다(옛 코드는 deleted_at을 거르지 않는다). 옛 코드를 띄우기
-- 전에 지운 행을 먼저 진짜로 지운다 — DELETE FROM schedules WHERE deleted_at IS NOT NULL (딸린 표는 CASCADE로 함께 지워진다). 손으로
-- 하는 단계이고 자동으로 하지 않는다.
ALTER TABLE schedules
    ADD COLUMN deleted_at TIMESTAMPTZ,
    ADD COLUMN deleted_by UUID,
    ADD COLUMN deleted_via VARCHAR(16),
    ADD CONSTRAINT ck_schedules_deleted_via
        CHECK (deleted_via IS NULL OR deleted_via IN ('APP', 'PROPOSAL', 'SYNC', 'TEAM')),
    ADD CONSTRAINT ck_schedules_deleted_fields
        CHECK ((deleted_at IS NULL) = (deleted_via IS NULL) AND (deleted_at IS NOT NULL OR deleted_by IS NULL));

-- 살아 있는 일정만 보는 색인은 지운 행을 담지 않는다. 고유 색인(옛 기기 짝)도 같다 — 지운 일정이 같은 바깥 일정을 다시 가져오는
-- 새 일정을 막지 않게. 표가 작아 CONCURRENTLY 없이 이 마이그레이션 안에서 다시 만든다(이 저장소의 마이그레이션은 트랜잭션 안에서 돈다).
DROP INDEX idx_schedules_user_start_at;
CREATE INDEX idx_schedules_user_start_at ON schedules (user_id, start_at) WHERE deleted_at IS NULL;

DROP INDEX idx_schedules_user_updated_at;
CREATE INDEX idx_schedules_user_updated_at ON schedules (user_id, updated_at DESC) WHERE deleted_at IS NULL;

DROP INDEX idx_schedules_user_category;
CREATE INDEX idx_schedules_user_category ON schedules (user_id, category_id) WHERE deleted_at IS NULL;

DROP INDEX idx_schedules_team_start;
CREATE INDEX idx_schedules_team_start ON schedules (team_id, start_at)
    WHERE team_id IS NOT NULL AND deleted_at IS NULL;

DROP INDEX idx_schedules_source_room;
CREATE INDEX idx_schedules_source_room ON schedules (user_id, source_platform, source_room_id, start_at)
    WHERE source_room_id IS NOT NULL AND deleted_at IS NULL;

-- CALENDAR-TABLES-LEGACY: 옛 기기 짝 칸의 고유 색인. 지울 때 이음을 풀어 트리거가 칸을 비우지만, 색인도 살아 있는 일정만 본다.
DROP INDEX uq_schedules_external_calendar_event;
CREATE UNIQUE INDEX uq_schedules_external_calendar_event
    ON schedules (user_id, external_calendar_provider, external_calendar_event_id)
    WHERE external_calendar_event_id IS NOT NULL AND deleted_at IS NULL;

-- 최근 지운 일정(Omni의 list_deleted_schedules·되살리기).
CREATE INDEX idx_schedules_user_deleted ON schedules (user_id, deleted_at DESC) WHERE deleted_at IS NOT NULL;

-- interpretations.cancelled_copies_enc는 남긴다. 일정째 지운 취소는 이제 사본 없이 일정 id만 적지만, "이번 회차만" 지운 취소는
-- 그 회차의 예외가 어땠는지(이름·장소 — 사용자가 쓴 글)를 여기에 봉인해 두고 되돌린다.
