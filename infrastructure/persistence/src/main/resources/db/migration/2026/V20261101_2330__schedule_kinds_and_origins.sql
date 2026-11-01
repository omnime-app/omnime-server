-- 재설계 PR-E: 일정 성격·출처·바탕 정리(설계: 모임·근무표·일정 재설계 2026-11-01 3-1·3-2·3-4·7절·10절·12절 ⑤·13절).
--
-- schedules              바탕 20칸만 남는다. status(늘 ACTIVE — CANCELLED를 적는 코드가 없다, 응답은 늘 "ACTIVE")·source·read_only·
--                        interpretation_id·source_*·anniversary 칸·updated_by·content_updated_at을 지운다. category_id 외래 키는 SET NULL →
--                        NO ACTION(RESTRICT처럼 막되 문장 끝에서 본다 — 탈퇴 파기는 한 문장의 CASCADE가 일정과 종류를 함께 지운다). 종류를
--                        지우는 코드가 살아 있는·지운 일정과 함께하는 사람 줄의 종류를 한 문장에서 먼저 비우고 곁 줄(근무·기념일)을 정리한다.
-- schedule_origins       출처는 만들 때의 사실이다(이음 상태로 계산하지 않는다). kind = AI · CALENDAR_DEVICE(아이폰 짝으로 만듦, 고칠 수
--                        있음) · CALENDAR_SERVER(서버가 가져옴, 읽기 전용). 줄이 없으면 MANUAL. 메신저 출처(platform·room_id·channel_name·
--                        external_message_id)와 해석(interpretation_id → interpretations SET NULL)도 여기. 색인은 모임 연동 중복 막기
--                        (hasFromRoom)의 LOWER(room_id)·LOWER(platform)에 맞춘 표현식 색인 — idx_schedules_source_room은 맞는 조회가 없어 지운다.
-- schedule_anniversaries 기념일의 처음 해(since_year)·며칠째 회차(milestone_days). 성격이 정해진 일정(종류나 모임 성격이 있음)이면 기념일일
--                        때만 줄이 있다(ScheduleShape). 종류 없는 개인 일정은 성격을 모르는 채로 값을 그대로 둔다(지금과 같다).
-- schedule_edit_history  "마지막 수정"은 이 표의 마지막 EDITED 줄이다. EDITED는 이제 바뀐 칸이 비어 있을 수 있다 — 바뀐 칸을 적지 않은
--                        수정(체크·색·기록 전 수정)의 표시이고, 앱의 수정 기록 목록·Omni에는 보이지 않는다. updated_by·content_updated_at이 있는
--                        일정에는 그 값 그대로(고친 사람·때) 한 줄을 백필한다(같은 줄이 이미 있으면 그대로) — 10-09 전 공유 일정의 "마지막 수정"과
--                        충돌 안내 이름이 사라지지 않게.
-- schedule_step_checks   하위 작업 체크의 한 곳. 반복 없는 일정은 occurrence_date = 시작 날(일정 시간대). step_id → schedule_steps CASCADE
--                        (넣기 전 고아 줄 정리). schedule_steps.done_at을 지운다.
-- schedule_checks        완료 체크(schedule_completions)와 함께하는 챌린지의 사람마다 체크(schedule_member_checks)를 합친다 — (일정, 회차,
--                        사람)마다 한 줄. 혼자 하는 일정의 완료는 주인의 줄이다. 함께하는 챌린지의 "완료"는 적지 않고 체크·참여 기간·빠짐에서
--                        센다(TogetherChallenges) — 옛 completions에 다시 적힌 완료는 옮기지 않는다(주인의 체크가 이미 있다).
-- schedule_occurrence_overrides  user_id(주인의 복사, FK 없음)와 그 색인을 지운다. 달력 조회는 일정과 이어 읽는다.
--
-- 멈춤: 읽던 모양과 다른 줄(status가 ACTIVE가 아님, 출처 값이 셋 밖, 읽기 전용인데 CALENDAR가 아님, 손으로 만든·캘린더 일정에 해석·메신저 칸,
--       성격이 기념일이 아닌 것으로 정해진 일정에 기념일 칸, 마지막 수정이 반쪽, 체크의 일정과 단계의 일정이 다름), 옮기기 전후 수·값이 어긋남 — 예외로
--       멈춘다(한 트랜잭션이라 아무것도 바뀌지 않는다).
-- 알림만: 고아 단계 체크·반복 없는 일정의 다른 날 체크(지금도 안 보인다)·반복 일정의 단계 done_at(시작 날 체크로 옮긴다)·주인이 없는 지운
--       일정의 완료(옮길 사람이 없다)·마지막 수정이 수정 기록의 더 새 줄로 바뀌는 일정 — 몇 줄인지 NOTICE로 남긴다.

-- ============================================================ 0. 옮기기 전 확인
DO $$
DECLARE
    bad TEXT;
BEGIN
    SELECT string_agg(id || ' ' || status, ', ') INTO bad FROM schedules WHERE status <> 'ACTIVE';
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'schedules whose status is not ACTIVE: %', bad;
    END IF;

    SELECT string_agg(id || ' ' || source, ', ') INTO bad FROM schedules WHERE source NOT IN ('MANUAL', 'AI', 'CALENDAR');
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'schedules with an unknown source: %', bad;
    END IF;

    SELECT string_agg(id || ' ' || source, ', ') INTO bad FROM schedules WHERE read_only AND source <> 'CALENDAR';
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'read-only schedules that are not calendar imports: %', bad;
    END IF;

    SELECT string_agg(id || ' ' || source, ', ') INTO bad
      FROM schedules
     WHERE source IN ('MANUAL', 'CALENDAR')
       AND (interpretation_id IS NOT NULL OR source_platform IS NOT NULL OR source_room_id IS NOT NULL
            OR source_channel_name IS NOT NULL OR source_external_message_id IS NOT NULL);
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'manual or calendar schedules carrying an interpretation or messenger origin: %', bad;
    END IF;

    SELECT string_agg(s.id::text, ', ') INTO bad
      FROM schedules s
      LEFT JOIN team_schedules t ON t.schedule_id = s.id
      LEFT JOIN schedule_categories c ON c.id = s.category_id
     WHERE (s.anniversary_since_year IS NOT NULL OR s.milestone_days IS NOT NULL)
       AND COALESCE(t.kind, c.type) <> 'ANNIVERSARY';
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'schedules with anniversary fields whose kind is set and not ANNIVERSARY: %', bad;
    END IF;

    SELECT string_agg(id::text, ', ') INTO bad
      FROM schedules WHERE (updated_by IS NULL) <> (content_updated_at IS NULL);
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'schedules with half a last edit: %', bad;
    END IF;

    SELECT string_agg(k.step_id || ' ' || k.schedule_id || ' ' || p.schedule_id, ', ') INTO bad
      FROM schedule_step_checks k JOIN schedule_steps p ON p.id = k.step_id
     WHERE p.schedule_id <> k.schedule_id;
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'step checks whose schedule is not the step''s: %', bad;
    END IF;
END $$;

-- 옮기기 전 값(끝에서 맞댄다). 지운 일정도 옮긴다.
CREATE TEMPORARY TABLE redesign_e_origins AS
SELECT id AS schedule_id,
       CASE WHEN source = 'AI' THEN 'AI' WHEN read_only THEN 'CALENDAR_SERVER' ELSE 'CALENDAR_DEVICE' END AS kind,
       interpretation_id, source_platform AS platform, source_channel_name AS channel_name,
       source_external_message_id AS external_message_id, source_room_id AS room_id
  FROM schedules
 WHERE source <> 'MANUAL';
CREATE TEMPORARY TABLE redesign_e_anniversaries AS
SELECT id AS schedule_id, anniversary_since_year AS since_year, milestone_days
  FROM schedules
 WHERE anniversary_since_year IS NOT NULL OR milestone_days IS NOT NULL;
CREATE TEMPORARY TABLE redesign_e_last_edits AS
SELECT id AS schedule_id, updated_by, content_updated_at FROM schedules WHERE updated_by IS NOT NULL;
-- 단계 체크: 반복 없는 일정은 done_at을 시작 날 하나로, 반복 일정은 지금 체크(고아 뺌) + 남아 있던 done_at을 시작 날로.
CREATE TEMPORARY TABLE redesign_e_step_checks AS
SELECT p.schedule_id, p.id AS step_id, ((s.start_at AT TIME ZONE s.timezone)::date) AS occurrence_date, p.done_at
  FROM schedule_steps p JOIN schedules s ON s.id = p.schedule_id
 WHERE p.done_at IS NOT NULL AND COALESCE(s.recurrence_rule, 'NONE') = 'NONE'
UNION ALL
SELECT k.schedule_id, k.step_id, k.occurrence_date, k.done_at
  FROM schedule_step_checks k
  JOIN schedule_steps p ON p.id = k.step_id
  JOIN schedules s ON s.id = k.schedule_id
 WHERE COALESCE(s.recurrence_rule, 'NONE') <> 'NONE'
UNION ALL
SELECT p.schedule_id, p.id, ((s.start_at AT TIME ZONE s.timezone)::date), p.done_at
  FROM schedule_steps p JOIN schedules s ON s.id = p.schedule_id
 WHERE p.done_at IS NOT NULL AND COALESCE(s.recurrence_rule, 'NONE') <> 'NONE'
   AND NOT EXISTS (SELECT 1 FROM schedule_step_checks k
                    WHERE k.step_id = p.id AND k.occurrence_date = (s.start_at AT TIME ZONE s.timezone)::date);
-- 완료·체크: 함께하는 챌린지의 사람마다 체크 + 완료 기록은 주인의 체크로(이미 있으면 그대로).
CREATE TEMPORARY TABLE redesign_e_checks AS
SELECT schedule_id, occurred_on, user_id, checked_at FROM schedule_member_checks
UNION ALL
SELECT d.schedule_id, d.occurred_on, s.user_id, d.completed_at
  FROM schedule_completions d JOIN schedules s ON s.id = d.schedule_id
 WHERE s.user_id IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM schedule_member_checks k
                    WHERE k.schedule_id = d.schedule_id AND k.occurred_on = d.occurred_on AND k.user_id = s.user_id);
CREATE TEMPORARY TABLE redesign_e_overrides AS
SELECT schedule_id, occurrence_date, cancelled, start_at, end_at, all_day, title_enc, location_enc FROM schedule_occurrence_overrides;
CREATE TEMPORARY TABLE redesign_e_counts (what TEXT PRIMARY KEY, before BIGINT NOT NULL);
INSERT INTO redesign_e_counts (what, before)
SELECT 'schedules', COUNT(*) FROM schedules
UNION ALL SELECT 'schedules alive', COUNT(*) FROM schedules WHERE deleted_at IS NULL
UNION ALL SELECT 'origin AI', COUNT(*) FROM schedules WHERE source = 'AI'
UNION ALL SELECT 'origin CALENDAR_DEVICE', COUNT(*) FROM schedules WHERE source = 'CALENDAR' AND NOT read_only
UNION ALL SELECT 'origin CALENDAR_SERVER', COUNT(*) FROM schedules WHERE source = 'CALENDAR' AND read_only
UNION ALL SELECT 'origin MANUAL', COUNT(*) FROM schedules WHERE source = 'MANUAL'
UNION ALL SELECT 'anniversaries', COUNT(*) FROM schedules WHERE anniversary_since_year IS NOT NULL OR milestone_days IS NOT NULL
UNION ALL SELECT 'step checks', COUNT(*) FROM redesign_e_step_checks
UNION ALL SELECT 'checks', COUNT(*) FROM redesign_e_checks
UNION ALL SELECT 'occurrence overrides', COUNT(*) FROM schedule_occurrence_overrides
UNION ALL SELECT 'edit history', COUNT(*) FROM schedule_edit_history
UNION ALL SELECT 'edit history backfill', COUNT(*) FROM redesign_e_last_edits e
                                           WHERE NOT EXISTS (SELECT 1 FROM schedule_edit_history h
                                                              WHERE h.schedule_id = e.schedule_id AND h.kind = 'EDITED'
                                                                AND h.editor_id = e.updated_by AND h.created_at = e.content_updated_at)
UNION ALL SELECT 'steps', COUNT(*) FROM schedule_steps;

DO $$
DECLARE
    n BIGINT;
BEGIN
    SELECT COUNT(*) INTO n FROM schedule_step_checks k WHERE NOT EXISTS (SELECT 1 FROM schedule_steps p WHERE p.id = k.step_id);
    IF n > 0 THEN
        RAISE NOTICE 'redesign E: % orphan step checks (their step is gone) are dropped', n;
    END IF;
    SELECT COUNT(*) INTO n
      FROM schedule_step_checks k JOIN schedule_steps p ON p.id = k.step_id JOIN schedules s ON s.id = k.schedule_id
     WHERE COALESCE(s.recurrence_rule, 'NONE') = 'NONE'
       AND NOT (p.done_at IS NOT NULL AND k.occurrence_date = (s.start_at AT TIME ZONE s.timezone)::date);
    IF n > 0 THEN
        RAISE NOTICE 'redesign E: % step checks of one-off schedules that were not shown (another day, or the step is not done) are dropped', n;
    END IF;
    SELECT COUNT(*) INTO n
      FROM schedule_steps p JOIN schedules s ON s.id = p.schedule_id
     WHERE p.done_at IS NOT NULL AND COALESCE(s.recurrence_rule, 'NONE') <> 'NONE';
    IF n > 0 THEN
        RAISE NOTICE 'redesign E: % steps of recurring schedules had done_at — moved to the check of the start day', n;
    END IF;
    SELECT COUNT(*) INTO n
      FROM schedule_completions d JOIN schedules s ON s.id = d.schedule_id WHERE s.user_id IS NULL;
    IF n > 0 THEN
        RAISE NOTICE 'redesign E: % completions of deleted schedules without an owner are dropped', n;
    END IF;
END $$;

-- ============================================================ 1. schedule_origins
CREATE TABLE schedule_origins (
    schedule_id         UUID PRIMARY KEY REFERENCES schedules (id) ON DELETE CASCADE,
    kind                VARCHAR(16) NOT NULL CONSTRAINT ck_schedule_origins_kind
                            CHECK (kind IN ('AI', 'CALENDAR_DEVICE', 'CALENDAR_SERVER')),
    interpretation_id   UUID REFERENCES interpretations (id) ON DELETE SET NULL,
    platform            VARCHAR(32),
    channel_name        VARCHAR(255),
    external_message_id VARCHAR(255),
    room_id             VARCHAR(255),
    -- 해석·메신저 출처는 AI만 갖는다(캘린더 일정의 원본은 캘린더 이음에 있다).
    CONSTRAINT ck_schedule_origins_messenger_is_ai
        CHECK (kind = 'AI' OR (interpretation_id IS NULL AND platform IS NULL AND channel_name IS NULL
                               AND external_message_id IS NULL AND room_id IS NULL))
);
CREATE INDEX idx_schedule_origins_room ON schedule_origins (LOWER(room_id), LOWER(platform)) WHERE room_id IS NOT NULL;
CREATE INDEX idx_schedule_origins_interpretation ON schedule_origins (interpretation_id) WHERE interpretation_id IS NOT NULL;
INSERT INTO schedule_origins (schedule_id, kind, interpretation_id, platform, channel_name, external_message_id, room_id)
SELECT schedule_id, kind, interpretation_id, platform, channel_name, external_message_id, room_id FROM redesign_e_origins;

-- ============================================================ 2. schedule_anniversaries
CREATE TABLE schedule_anniversaries (
    schedule_id    UUID PRIMARY KEY REFERENCES schedules (id) ON DELETE CASCADE,
    since_year     INT CONSTRAINT ck_schedule_anniversaries_since_year CHECK (since_year BETWEEN 1900 AND 2999),
    milestone_days VARCHAR(128) CONSTRAINT ck_schedule_anniversaries_milestones
                       CHECK (milestone_days ~ '^[1-9][0-9]{0,4}(,[1-9][0-9]{0,4})*$'),
    CONSTRAINT ck_schedule_anniversaries_some CHECK (since_year IS NOT NULL OR milestone_days IS NOT NULL)
);
INSERT INTO schedule_anniversaries (schedule_id, since_year, milestone_days)
SELECT schedule_id, since_year, milestone_days FROM redesign_e_anniversaries;

-- ============================================================ 3. 수정 기록 — 마지막 수정
ALTER TABLE schedule_edit_history DROP CONSTRAINT ck_schedule_edit_history_changes;
ALTER TABLE schedule_edit_history ADD CONSTRAINT ck_schedule_edit_history_changes
    CHECK ((kind <> 'HANDED_OVER' OR changes_enc IS NULL) AND (kind <> 'CREATED' OR changes_enc IS NOT NULL));
INSERT INTO schedule_edit_history (id, schedule_id, editor_id, kind, changes_enc, created_at)
SELECT gen_random_uuid(), e.schedule_id, e.updated_by, 'EDITED', NULL, e.content_updated_at
  FROM redesign_e_last_edits e
 WHERE NOT EXISTS (SELECT 1 FROM schedule_edit_history h
                    WHERE h.schedule_id = e.schedule_id AND h.kind = 'EDITED'
                      AND h.editor_id = e.updated_by AND h.created_at = e.content_updated_at);
-- 마지막 수정을 읽는 길(가장 새 EDITED 줄)을 받는 색인.
CREATE INDEX idx_schedule_edit_history_last_edit ON schedule_edit_history (schedule_id, created_at DESC, id DESC)
    WHERE kind = 'EDITED';

-- ============================================================ 4. 하위 작업 체크 — 한 곳
DELETE FROM schedule_step_checks;
INSERT INTO schedule_step_checks (schedule_id, step_id, occurrence_date, done_at)
SELECT schedule_id, step_id, occurrence_date, done_at FROM redesign_e_step_checks;
ALTER TABLE schedule_step_checks
    ADD CONSTRAINT fk_schedule_step_checks_step FOREIGN KEY (step_id) REFERENCES schedule_steps (id) ON DELETE CASCADE;
ALTER TABLE schedule_steps DROP COLUMN done_at;

-- ============================================================ 5. schedule_checks — 완료·사람마다 체크
CREATE TABLE schedule_checks (
    schedule_id UUID NOT NULL REFERENCES schedules (id) ON DELETE CASCADE,
    occurred_on DATE NOT NULL,
    user_id     UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    checked_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (schedule_id, occurred_on, user_id)
);
CREATE INDEX idx_schedule_checks_occurred_on ON schedule_checks (occurred_on);
INSERT INTO schedule_checks (schedule_id, occurred_on, user_id, checked_at)
SELECT schedule_id, occurred_on, user_id, checked_at FROM redesign_e_checks;
DROP TABLE schedule_completions;
DROP TABLE schedule_member_checks;

-- ============================================================ 6. 회차 예외 — 주인의 복사 지움
DROP INDEX idx_occurrence_overrides_user_moved;
ALTER TABLE schedule_occurrence_overrides DROP COLUMN user_id;
-- 옮긴 회차가 기간과 겹치는 계열을 데려오는 달력 조건(EXISTS)은 일정마다 PK(schedule_id, occurrence_date)로 짚는다.
CREATE INDEX idx_occurrence_overrides_moved ON schedule_occurrence_overrides (schedule_id, start_at) WHERE start_at IS NOT NULL;

-- ============================================================ 7. 바탕 칸 지우기
DROP INDEX idx_schedules_source_room;
ALTER TABLE schedules
    DROP CONSTRAINT schedules_interpretation_id_fkey,
    DROP COLUMN status,
    DROP COLUMN source,
    DROP COLUMN read_only,
    DROP COLUMN interpretation_id,
    DROP COLUMN source_platform,
    DROP COLUMN source_channel_name,
    DROP COLUMN source_external_message_id,
    DROP COLUMN source_room_id,
    DROP COLUMN anniversary_since_year,
    DROP COLUMN milestone_days,
    DROP COLUMN updated_by,
    DROP COLUMN content_updated_at;

-- ============================================================ 8. 종류 외래 키 — DB가 몰래 비우지 않게
ALTER TABLE schedules DROP CONSTRAINT schedules_category_id_fkey,
    ADD CONSTRAINT schedules_category_id_fkey FOREIGN KEY (category_id) REFERENCES schedule_categories (id);
ALTER TABLE schedule_members DROP CONSTRAINT schedule_members_category_id_fkey,
    ADD CONSTRAINT schedule_members_category_id_fkey FOREIGN KEY (category_id) REFERENCES schedule_categories (id);

-- ============================================================ 9. 맞대기
DO $$
DECLARE
    bad TEXT;
    n BIGINT;
BEGIN
    WITH after AS (
        SELECT 'schedules' AS what, COUNT(*) AS n FROM schedules
        UNION ALL SELECT 'schedules alive', COUNT(*) FROM schedules WHERE deleted_at IS NULL
        UNION ALL SELECT 'origin AI', COUNT(*) FROM schedule_origins WHERE kind = 'AI'
        UNION ALL SELECT 'origin CALENDAR_DEVICE', COUNT(*) FROM schedule_origins WHERE kind = 'CALENDAR_DEVICE'
        UNION ALL SELECT 'origin CALENDAR_SERVER', COUNT(*) FROM schedule_origins WHERE kind = 'CALENDAR_SERVER'
        UNION ALL SELECT 'origin MANUAL', COUNT(*) FROM schedules s
                                            WHERE NOT EXISTS (SELECT 1 FROM schedule_origins o WHERE o.schedule_id = s.id)
        UNION ALL SELECT 'anniversaries', COUNT(*) FROM schedule_anniversaries
        UNION ALL SELECT 'step checks', COUNT(*) FROM schedule_step_checks
        UNION ALL SELECT 'checks', COUNT(*) FROM schedule_checks
        UNION ALL SELECT 'occurrence overrides', COUNT(*) FROM schedule_occurrence_overrides
        UNION ALL SELECT 'steps', COUNT(*) FROM schedule_steps)
    SELECT string_agg(c.what || ' ' || c.before || ' -> ' || COALESCE(a.n::text, '?'), ', ') INTO bad
      FROM redesign_e_counts c LEFT JOIN after a ON a.what = c.what
     WHERE c.what NOT IN ('edit history', 'edit history backfill') AND a.n IS DISTINCT FROM c.before;
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'redesign E counts differ: %', bad;
    END IF;

    SELECT (SELECT before FROM redesign_e_counts WHERE what = 'edit history')
         + (SELECT before FROM redesign_e_counts WHERE what = 'edit history backfill')
         - (SELECT COUNT(*) FROM schedule_edit_history) INTO n;
    IF n <> 0 THEN
        RAISE EXCEPTION 'redesign E edit history count is off by %', n;
    END IF;

    -- 줄 값: 옮기기 전 사진과 옮긴 표가 양쪽으로 같다.
    SELECT COUNT(*) INTO n FROM (
        (SELECT schedule_id, kind, interpretation_id, platform, channel_name, external_message_id, room_id FROM redesign_e_origins
         EXCEPT SELECT schedule_id, kind, interpretation_id, platform, channel_name, external_message_id, room_id FROM schedule_origins)
        UNION ALL
        (SELECT schedule_id, kind, interpretation_id, platform, channel_name, external_message_id, room_id FROM schedule_origins
         EXCEPT SELECT schedule_id, kind, interpretation_id, platform, channel_name, external_message_id, room_id FROM redesign_e_origins)) x;
    IF n > 0 THEN
        RAISE EXCEPTION 'redesign E: % origin rows differ from the old columns', n;
    END IF;
    SELECT COUNT(*) INTO n FROM (
        (SELECT * FROM redesign_e_anniversaries EXCEPT SELECT schedule_id, since_year, milestone_days FROM schedule_anniversaries)
        UNION ALL
        (SELECT schedule_id, since_year, milestone_days FROM schedule_anniversaries EXCEPT SELECT * FROM redesign_e_anniversaries)) x;
    IF n > 0 THEN
        RAISE EXCEPTION 'redesign E: % anniversary rows differ from the old columns', n;
    END IF;
    SELECT COUNT(*) INTO n FROM (
        (SELECT * FROM redesign_e_step_checks EXCEPT SELECT schedule_id, step_id, occurrence_date, done_at FROM schedule_step_checks)
        UNION ALL
        (SELECT schedule_id, step_id, occurrence_date, done_at FROM schedule_step_checks EXCEPT SELECT * FROM redesign_e_step_checks)) x;
    IF n > 0 THEN
        RAISE EXCEPTION 'redesign E: % step check rows differ', n;
    END IF;
    SELECT COUNT(*) INTO n FROM (
        (SELECT * FROM redesign_e_checks EXCEPT SELECT schedule_id, occurred_on, user_id, checked_at FROM schedule_checks)
        UNION ALL
        (SELECT schedule_id, occurred_on, user_id, checked_at FROM schedule_checks EXCEPT SELECT * FROM redesign_e_checks)) x;
    IF n > 0 THEN
        RAISE EXCEPTION 'redesign E: % check rows differ', n;
    END IF;
    SELECT COUNT(*) INTO n FROM (
        (SELECT * FROM redesign_e_overrides
         EXCEPT SELECT schedule_id, occurrence_date, cancelled, start_at, end_at, all_day, title_enc, location_enc
                  FROM schedule_occurrence_overrides)
        UNION ALL
        (SELECT schedule_id, occurrence_date, cancelled, start_at, end_at, all_day, title_enc, location_enc
           FROM schedule_occurrence_overrides EXCEPT SELECT * FROM redesign_e_overrides)) x;
    IF n > 0 THEN
        RAISE EXCEPTION 'redesign E: % occurrence override rows differ', n;
    END IF;

    -- 마지막 수정: 가장 새 EDITED 줄이 옛 칸(고친 사람·때)과 같다. 다른 것은 옛 칸보다 새 EDITED 줄이 있던 일정뿐이어야 한다(그 줄이 마지막
    -- 수정이 된다 — 알림만).
    WITH last_edit AS (
        SELECT DISTINCT ON (schedule_id) schedule_id, editor_id, created_at
          FROM schedule_edit_history WHERE kind = 'EDITED' ORDER BY schedule_id, created_at DESC, id DESC)
    SELECT string_agg(e.schedule_id::text, ', ') INTO bad
      FROM redesign_e_last_edits e LEFT JOIN last_edit l ON l.schedule_id = e.schedule_id
     WHERE (l.editor_id, l.created_at) IS DISTINCT FROM (e.updated_by, e.content_updated_at)
       AND NOT (l.created_at > e.content_updated_at);
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'redesign E: last edit differs from updated_by/content_updated_at: %', bad;
    END IF;
    WITH last_edit AS (
        SELECT DISTINCT ON (schedule_id) schedule_id, editor_id, created_at
          FROM schedule_edit_history WHERE kind = 'EDITED' ORDER BY schedule_id, created_at DESC, id DESC)
    SELECT COUNT(*) INTO n
      FROM last_edit l LEFT JOIN redesign_e_last_edits e ON e.schedule_id = l.schedule_id
     WHERE (l.editor_id, l.created_at) IS DISTINCT FROM (e.updated_by, e.content_updated_at);
    IF n > 0 THEN
        RAISE NOTICE 'redesign E: % schedules now read their last edit from a newer edit history row than updated_by', n;
    END IF;
END $$;

DROP TABLE redesign_e_origins;
DROP TABLE redesign_e_anniversaries;
DROP TABLE redesign_e_last_edits;
DROP TABLE redesign_e_step_checks;
DROP TABLE redesign_e_checks;
DROP TABLE redesign_e_overrides;
DROP TABLE redesign_e_counts;
