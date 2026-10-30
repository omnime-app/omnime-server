-- 캘린더 연동 표 재설계 배포 B(V20261029_1130) 뒤에 같은 사본에서 돌린다. deploy-b-before.sql의 머리말을 본다.
--   same  deploy-b-before.sql의 같은 이름 줄과 값이 같아야 한다
--   zero  0이어야 한다(옛 표·옛 칸·트리거가 남지 않았고, 출처 값이 정리됐다)
-- 시험(CalendarTablesDropLegacyMigrationTest)도 이 파일로 판정한다.

SELECT kind, check_name, value
FROM (VALUES
          (1, 'same', 'schedules_total', (SELECT count(*) FROM schedules)),
          (2, 'same', 'schedules_source_AI', (SELECT count(*) FROM schedules WHERE source = 'AI')),
          (3, 'same', 'schedules_source_CALENDAR', (SELECT count(*) FROM schedules WHERE source = 'CALENDAR')),
          (4, 'same', 'schedules_source_MANUAL', (SELECT count(*) FROM schedules WHERE source = 'MANUAL')),
          (5, 'same', 'schedules_read_only', (SELECT count(*) FROM schedules WHERE read_only)),
          (6, 'same', 'schedules_read_only_alive',
           (SELECT count(*) FROM schedules WHERE read_only AND deleted_at IS NULL)),
          (7, 'same', 'calendar_connections_server', (SELECT count(*) FROM calendar_connections WHERE reader = 'SERVER')),
          (8, 'same', 'calendar_connections_device', (SELECT count(*) FROM calendar_connections WHERE reader = 'DEVICE')),
          (9, 'same', 'calendar_connections_with_mark_secret',
           (SELECT count(*) FROM calendar_connections WHERE mark_secret IS NOT NULL)),
          (10, 'same', 'calendar_connection_calendars', (SELECT count(*) FROM calendar_connection_calendars)),
          (11, 'same', 'links_device_imported',
           (SELECT count(*) FROM calendar_event_links l JOIN calendar_connections c ON c.id = l.connection_id
            WHERE c.reader = 'DEVICE' AND l.origin = 'IMPORTED')),
          (12, 'same', 'links_device_exported',
           (SELECT count(*) FROM calendar_event_links l JOIN calendar_connections c ON c.id = l.connection_id
            WHERE c.reader = 'DEVICE' AND l.origin = 'EXPORTED')),
          (13, 'same', 'links_server_linked',
           (SELECT count(*) FROM calendar_event_links l JOIN calendar_connections c ON c.id = l.connection_id
            WHERE c.reader = 'SERVER' AND l.state = 'LINKED')),
          (14, 'same', 'links_server_skipped',
           (SELECT count(*) FROM calendar_event_links l JOIN calendar_connections c ON c.id = l.connection_id
            WHERE c.reader = 'SERVER' AND l.state = 'SKIPPED')),
          (15, 'same', 'device_imported_schedules',
           (SELECT count(DISTINCT l.schedule_id) FROM calendar_event_links l
                JOIN calendar_connections c ON c.id = l.connection_id
            WHERE c.reader = 'DEVICE' AND l.origin = 'IMPORTED' AND l.state = 'LINKED')),
          (20, 'zero', 'read_only_outside_calendar',
           (SELECT count(*) FROM schedules WHERE read_only AND source <> 'CALENDAR')),
          (21, 'zero', 'unknown_source_values',
           (SELECT count(*) FROM schedules WHERE source NOT IN ('MANUAL', 'AI', 'CALENDAR'))),
          (22, 'zero', 'calendar_schedules_with_source_columns',
           (SELECT count(*) FROM schedules
            WHERE source = 'CALENDAR'
              AND (source_platform IS NOT NULL OR source_room_id IS NOT NULL OR source_channel_name IS NOT NULL
                   OR source_external_message_id IS NOT NULL))),
          (23, 'zero', 'device_imported_not_calendar',
           (SELECT count(*) FROM schedules s
            WHERE s.source <> 'CALENDAR'
              AND EXISTS (SELECT 1 FROM calendar_event_links l JOIN calendar_connections c ON c.id = l.connection_id
                          WHERE l.schedule_id = s.id AND c.reader = 'DEVICE' AND l.origin = 'IMPORTED'
                            AND l.state = 'LINKED'))),
          (24, 'zero', 'legacy_tables_left',
           (SELECT count(*) FROM (VALUES ('calendar_import_accounts'), ('calendar_import_skipped_events'),
                                         ('calendar_sync_links'), ('calendar_sync_states'),
                                         ('calendar_sync_identities'), ('calendar_migration_drift')) t(name)
            WHERE to_regclass(t.name) IS NOT NULL)),
          (25, 'zero', 'legacy_columns_left',
           (SELECT count(*) FROM information_schema.columns
            WHERE table_schema = current_schema() AND table_name = 'schedules'
              AND column_name LIKE 'external\_calendar\_%')),
          (26, 'zero', 'legacy_triggers_left',
           (SELECT count(*) FROM pg_trigger t JOIN pg_class r ON r.oid = t.tgrelid
            WHERE NOT t.tgisinternal AND r.relnamespace = current_schema()::regnamespace
              AND (t.tgname LIKE 'legacy\_%' OR t.tgname LIKE 'mirror\_%')))
     ) AS checks(position, kind, check_name, value)
ORDER BY position;
