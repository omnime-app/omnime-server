-- 캘린더 연동 표 재설계 배포 B(V20261029_1130) 전에 운영 DB 사본에서 돌린다. 짝인 deploy-b-after.sql을 마이그레이션 뒤 같은
-- 사본에서 돌려 견준다. 한 줄에 (kind, check, value)이다.
--   same  마이그레이션 뒤 deploy-b-after.sql의 같은 이름 줄과 값이 같아야 한다(마이그레이션이 만들 결과를 지금 표로 셈한 것)
--   zero  0이어야 한다. 0이 아니면 배포하지 말고 그 행을 먼저 본다(A2의 대조 조회 parity.sql이 0행이던 것과 같은 점검)
--   info  알고 넘어가는 수. 마이그레이션이 바로잡거나(repairable) 끊기 정리가 지운다(unrepairable)
--
-- 돌리는 법(사본 주소는 환경변수로 — 명령에 비밀번호를 적지 않는다):
--   psql "$DB_COPY_URL" -At -F ' ' -f deploy-b-before.sql > before.txt
--   (사본에 마이그레이션 적용: 이 브랜치 서버를 사본에 붙여 한 번 띄우거나 flyway migrate)
--   psql "$DB_COPY_URL" -At -F ' ' -f deploy-b-after.sql > after.txt
--   diff <(grep '^same' before.txt) <(grep '^same' after.txt)   # 빈 출력이어야 한다
--   grep -E '^zero' before.txt after.txt | grep -v ' 0$'          # 빈 출력이어야 한다
-- 두 번 사이에 사본에 다른 쓰기가 없어야 한다.

WITH device_imported AS (SELECT DISTINCT l.schedule_id
                         FROM calendar_event_links l
                                  JOIN calendar_connections c ON c.id = l.connection_id
                         WHERE c.reader = 'DEVICE' AND l.origin = 'IMPORTED' AND l.state = 'LINKED'),
     becomes_calendar AS (SELECT s.id
                          FROM schedules s
                          WHERE s.source = 'IMPORTED'
                             OR (s.source = 'MANUAL'
                              AND (s.external_calendar_imported
                                   OR s.id IN (SELECT schedule_id FROM device_imported)))),
     naver_without_link AS (SELECT s.*
                            FROM schedules s
                            WHERE s.source = 'IMPORTED'
                              AND s.deleted_at IS NULL
                              AND NOT EXISTS (SELECT 1
                                              FROM calendar_event_links l
                                                       JOIN calendar_connections c ON c.id = l.connection_id
                                              WHERE l.schedule_id = s.id AND c.reader = 'SERVER'
                                                AND l.state = 'LINKED')),
     -- 마이그레이션 2단계가 이음으로 옮길 수 있는 것(같은 조건).
     repairable AS (SELECT DISTINCT c.id AS connection_id, n.source_external_message_id
                    FROM naver_without_link n
                             JOIN calendar_connections c
                                  ON c.user_id = n.user_id AND c.provider_key = n.source_platform
                                      AND c.reader = 'SERVER'
                    WHERE n.source_external_message_id IS NOT NULL
                      AND NOT EXISTS (SELECT 1 FROM calendar_event_links l
                                      WHERE l.connection_id = c.id
                                        AND l.external_event_id = n.source_external_message_id))
SELECT kind, check_name, value
FROM (VALUES
          (1, 'same', 'schedules_total', (SELECT count(*) FROM schedules)),
          (2, 'same', 'schedules_source_AI', (SELECT count(*) FROM schedules WHERE source = 'AI')),
          (3, 'same', 'schedules_source_CALENDAR', (SELECT count(*) FROM becomes_calendar)),
          (4, 'same', 'schedules_source_MANUAL',
           (SELECT count(*) FROM schedules WHERE source = 'MANUAL' AND id NOT IN (SELECT id FROM becomes_calendar))),
          (5, 'same', 'schedules_read_only', (SELECT count(*) FROM schedules WHERE read_only OR source = 'IMPORTED')),
          (6, 'same', 'schedules_read_only_alive',
           (SELECT count(*) FROM schedules WHERE (read_only OR source = 'IMPORTED') AND deleted_at IS NULL)),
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
            WHERE c.reader = 'SERVER' AND l.state = 'LINKED') + (SELECT count(*) FROM repairable)),
          (14, 'same', 'links_server_skipped',
           (SELECT count(*) FROM calendar_event_links l JOIN calendar_connections c ON c.id = l.connection_id
            WHERE c.reader = 'SERVER' AND l.state = 'SKIPPED')),
          (15, 'same', 'device_imported_schedules', (SELECT count(*) FROM device_imported)),
          (20, 'zero', 'drift_rows', (SELECT count(*) FROM calendar_migration_drift)),
          (21, 'zero', 'read_only_mismatch',
           (SELECT count(*) FROM schedules WHERE read_only IS DISTINCT FROM (source = 'IMPORTED'))),
          (22, 'zero', 'device_pair_without_link',
           (SELECT count(*) FROM schedules s
            WHERE s.external_calendar_event_id IS NOT NULL
              AND NOT EXISTS (SELECT 1 FROM calendar_event_links l JOIN calendar_connections c ON c.id = l.connection_id
                              WHERE l.schedule_id = s.id AND c.reader = 'DEVICE' AND c.user_id = s.user_id
                                AND c.provider_key = s.external_calendar_provider
                                AND l.external_event_id = s.external_calendar_event_id
                                AND l.origin = CASE WHEN s.external_calendar_imported THEN 'IMPORTED' ELSE 'EXPORTED' END))),
          (23, 'zero', 'device_link_without_pair',
           (SELECT count(*) FROM calendar_event_links l JOIN calendar_connections c ON c.id = l.connection_id
            WHERE c.reader = 'DEVICE'
              AND NOT EXISTS (SELECT 1 FROM schedules s
                              WHERE s.id = l.schedule_id AND s.external_calendar_provider = c.provider_key
                                AND s.external_calendar_event_id = l.external_event_id))),
          (24, 'zero', 'server_link_old_only',
           (SELECT count(*) FROM calendar_sync_links o
            WHERE NOT EXISTS (SELECT 1 FROM calendar_event_links l WHERE l.id = o.id AND l.state = 'LINKED'))),
          (25, 'zero', 'server_link_new_only',
           (SELECT count(*) FROM calendar_event_links l JOIN calendar_connections c ON c.id = l.connection_id
            WHERE c.reader = 'SERVER' AND l.state = 'LINKED'
              AND NOT EXISTS (SELECT 1 FROM calendar_sync_links o WHERE o.id = l.id))),
          (26, 'zero', 'unknown_source_values',
           (SELECT count(*) FROM schedules WHERE source NOT IN ('MANUAL', 'AI', 'IMPORTED'))),
          (30, 'info', 'naver_alive_without_link_repairable', (SELECT count(*) FROM repairable)),
          (31, 'info', 'naver_alive_without_link_unrepairable',
           (SELECT count(*) FROM naver_without_link) - (SELECT count(*) FROM repairable)),
          (32, 'info', 'manual_becoming_calendar',
           (SELECT count(*) FROM becomes_calendar b JOIN schedules s ON s.id = b.id WHERE s.source = 'MANUAL'))
     ) AS checks(position, kind, check_name, value)
ORDER BY position;
