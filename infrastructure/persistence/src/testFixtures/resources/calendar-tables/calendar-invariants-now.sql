-- 배포 B(deploy-b-after.sql)의 zero 줄을 지금 스키마로 옮긴 판(재설계 PR-E — 출처·읽기 전용 칸이 schedule_origins로 갔다). 끝까지 올린 DB에서
-- 캘린더 연동 E2E(CalendarTablesE2ETest)가 걸음마다 돌린다. 배포 B 사본 연습은 deploy-b-after.sql 그대로다(그때의 칸을 읽는다).

SELECT kind, check_name, value
FROM (VALUES
          (20, 'zero', 'read_only_outside_calendar',
           (SELECT count(*) FROM schedule_origins WHERE kind NOT IN ('AI', 'CALENDAR_DEVICE', 'CALENDAR_SERVER'))),
          (22, 'zero', 'calendar_schedules_with_source_columns',
           (SELECT count(*) FROM schedule_origins
            WHERE kind <> 'AI'
              AND (platform IS NOT NULL OR room_id IS NOT NULL OR channel_name IS NOT NULL OR external_message_id IS NOT NULL))),
          (23, 'zero', 'device_imported_not_calendar',
           (SELECT count(*) FROM schedules s
            WHERE NOT EXISTS (SELECT 1 FROM schedule_origins o
                               WHERE o.schedule_id = s.id AND o.kind IN ('CALENDAR_DEVICE', 'CALENDAR_SERVER'))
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
