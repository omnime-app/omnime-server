-- 캘린더 연동 표 재설계 3단계(배포 B): 옛 표·옛 칸·맞추기 트리거를 지우고 일정의 출처 값을 정리한다.
-- 설계: ~/temp/omnime/plan/2026-10-26/calendar-tables-redesign-2026-10-26.html (5-3절)
--
-- 앱 최소 버전이 1.12.0이 되어(2026-10-29) 옛 표를 읽는 서버(A1)로 되돌릴 일이 없다. 그래서:
--   1. 옛 ↔ 새 맞추기 트리거와 함수를 지운다(V20261026_0700·V20261026_0727). 아래 일정 고치기보다 먼저다 — 옛 트리거
--      legacy_schedules_read_only가 살아 있으면 출처를 CALENDAR로 바꾸는 순간 read_only를 거짓으로 덮는다.
--   2. 출처 칸(source_*)에만 남은 네이버 일정의 원본을 이음으로 옮긴다(이음이 없는 살아 있는 것만, 보통 0건).
--   3. schedules.source를 정리한다. IMPORTED → CALENDAR(네이버 예약, read_only 그대로 참), 아이폰에서 가져온 MANUAL →
--      CALENDAR(read_only 거짓). 네이버 일정의 source_* 4칸은 비운다 — 원본은 이음에 있고 그 칸은 메신저 전용으로 돌아간다.
--   4. 옛 표 5개(calendar_import_accounts·calendar_import_skipped_events·calendar_sync_links·calendar_sync_states·
--      calendar_sync_identities), 일정의 옛 짝 칸 3개(external_calendar_*)와 그 고유 색인, 옮기는 동안의 기록 표
--      calendar_migration_drift를 지운다.
--
-- **되돌릴 수 없다.** 운영 DB 사본에서 calendar-tables/deploy-b-before.sql → 이 마이그레이션 → deploy-b-after.sql을 돌려
-- 같아야 할 수가 같은지 먼저 본다(infrastructure/persistence/src/testFixtures/resources/calendar-tables/).
--
-- 한 트랜잭션이라 어느 문장에서 멈추면 전부 되돌아가고 서버가 뜨지 않는다(옛 서버로 되돌리면 그대로 돈다). 고치는 문장은 조건을
-- 걸어 이미 맞는 행은 건드리지 않고, 지우는 문장은 IF EXISTS다. 옛 표는 CASCADE 없이 지운다 — 모르는 것이 그 표에 기대고 있으면
-- 지우지 않고 멈춰야 한다. 끝 무렵의 점검(DO 블록)도 정리가 빠뜨린 행이 있으면 멈춘다.
--
-- 옛 서버(A2)와 겹쳐 돌지 않게 배포한다 — A2는 네이버 일정을 IMPORTED로, 아이폰에서 가져온 일정을 MANUAL로 적고 옛 표를 직접
-- 지우는 길이 남아 있다.

-- ── 1. 맞추기 트리거·함수 ───────────────────────────────────────────────────────────────────────────

DROP TRIGGER IF EXISTS legacy_schedules_read_only ON schedules;
DROP TRIGGER IF EXISTS legacy_schedules_pair ON schedules;
DROP TRIGGER IF EXISTS legacy_calendar_sync_states ON calendar_sync_states;
DROP TRIGGER IF EXISTS legacy_calendar_sync_identities ON calendar_sync_identities;
DROP TRIGGER IF EXISTS legacy_calendar_import_accounts ON calendar_import_accounts;
DROP TRIGGER IF EXISTS legacy_calendar_sync_links ON calendar_sync_links;
DROP TRIGGER IF EXISTS legacy_calendar_import_skipped_events ON calendar_import_skipped_events;
DROP TRIGGER IF EXISTS mirror_calendar_connections ON calendar_connections;
DROP TRIGGER IF EXISTS mirror_calendar_connection_calendars ON calendar_connection_calendars;
DROP TRIGGER IF EXISTS mirror_calendar_event_links ON calendar_event_links;

DROP FUNCTION IF EXISTS legacy_schedule_read_only();
DROP FUNCTION IF EXISTS legacy_schedule_pair();
DROP FUNCTION IF EXISTS legacy_sync_state();
DROP FUNCTION IF EXISTS legacy_sync_identity();
DROP FUNCTION IF EXISTS legacy_import_account();
DROP FUNCTION IF EXISTS legacy_sync_link();
DROP FUNCTION IF EXISTS legacy_skipped_event();
DROP FUNCTION IF EXISTS legacy_device_connection(UUID, VARCHAR);
DROP FUNCTION IF EXISTS mirror_connection();
DROP FUNCTION IF EXISTS mirror_connection_calendar();
DROP FUNCTION IF EXISTS mirror_event_link();
DROP FUNCTION IF EXISTS mirror_import_account(UUID);

-- ── 2. 출처 칸에만 남은 네이버 원본 → 이음 ─────────────────────────────────────────────────────────────
--
-- 동기화는 회차 끝에 이음을 적는다. 그 전에 멈췄으면 일정만 있고 이음이 없는데, 지금까지는 다음 회차가 출처 칸으로 그 일정을
-- 다시 찾았다. 출처 칸을 비우면 그 길이 사라지므로 비우기 전에 이음으로 옮긴다. 연결이 없거나(끊는 중) 같은 예약의 이음이 이미
-- 있으면 옮기지 않는다 — 그 일정은 끊기 정리(이음 없는 읽기 전용 일정)가 지운다.

INSERT INTO calendar_event_links (id, connection_id, schedule_id, external_calendar_id, external_event_id, origin, state,
                                  last_synced_at)
SELECT DISTINCT ON (c.id, s.source_external_message_id)
       gen_random_uuid(), c.id, s.id, s.source_room_id, s.source_external_message_id, 'IMPORTED', 'LINKED', NOW()
FROM schedules s
         JOIN calendar_connections c
              ON c.user_id = s.user_id AND c.provider_key = s.source_platform AND c.reader = 'SERVER'
WHERE s.source = 'IMPORTED'
  AND s.deleted_at IS NULL
  AND s.source_external_message_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM calendar_event_links l WHERE l.schedule_id = s.id AND l.connection_id = c.id)
  AND NOT EXISTS (SELECT 1 FROM calendar_event_links l
                  WHERE l.connection_id = c.id AND l.external_event_id = s.source_external_message_id)
ORDER BY c.id, s.source_external_message_id, s.created_at, s.id
ON CONFLICT DO NOTHING;

-- ── 3. 출처 값 ──────────────────────────────────────────────────────────────────────────────────────

-- 네이버 예약은 읽기 전용이다. A1부터 트리거가 맞춰 왔으니 바뀌는 행이 없어야 한다 — 맞지 않던 행이 있어도 여기서 바로잡는다.
UPDATE schedules SET read_only = TRUE WHERE source = 'IMPORTED' AND NOT read_only;

-- 아이폰에서 가져온 일정. 기준은 이음(기기 연결의 IMPORTED)이고, 옛 칸(external_calendar_imported)이 참인 행도 함께 본다 — A2
-- 동안 둘은 같았다(parity 0행). 지운 일정도 바꾼다(되살리면 같은 출처로 돌아온다). AI가 만든 일정은 건드리지 않는다.
UPDATE schedules s
SET source = 'CALENDAR'
WHERE s.source = 'MANUAL'
  AND (s.external_calendar_imported
       OR EXISTS (SELECT 1
                  FROM calendar_event_links l
                           JOIN calendar_connections c ON c.id = l.connection_id
                  WHERE l.schedule_id = s.id
                    AND c.reader = 'DEVICE'
                    AND l.origin = 'IMPORTED'
                    AND l.state = 'LINKED'));

-- 네이버 예약. 출처 칸 4개는 비운다 — 원본은 이음에 있다.
UPDATE schedules
SET source                     = 'CALENDAR',
    source_platform            = NULL,
    source_room_id             = NULL,
    source_channel_name        = NULL,
    source_external_message_id = NULL
WHERE source = 'IMPORTED';

-- 읽기 전용은 서버가 한 방향으로 가져온 일정뿐이다. 남아 있으면 위 정리가 빠뜨린 것이라 멈춘다.
DO
$$
BEGIN
    IF EXISTS (SELECT 1 FROM schedules WHERE read_only AND source <> 'CALENDAR') THEN
        RAISE EXCEPTION 'read_only schedules outside CALENDAR remain';
    END IF;
    IF EXISTS (SELECT 1 FROM schedules WHERE source NOT IN ('MANUAL', 'AI', 'CALENDAR')) THEN
        RAISE EXCEPTION 'unknown schedules.source values remain';
    END IF;
END;
$$;

-- ── 4. 옛 칸·옛 표 ──────────────────────────────────────────────────────────────────────────────────

DROP INDEX IF EXISTS uq_schedules_external_calendar_event;
ALTER TABLE schedules
    DROP COLUMN IF EXISTS external_calendar_provider,
    DROP COLUMN IF EXISTS external_calendar_event_id,
    DROP COLUMN IF EXISTS external_calendar_imported;

-- 건너뛴 예약이 계정을 외래 키로 가리켜 먼저 지운다.
DROP TABLE IF EXISTS calendar_import_skipped_events;
DROP TABLE IF EXISTS calendar_import_accounts;
DROP TABLE IF EXISTS calendar_sync_links;
DROP TABLE IF EXISTS calendar_sync_states;
DROP TABLE IF EXISTS calendar_sync_identities;
DROP TABLE IF EXISTS calendar_migration_drift;
