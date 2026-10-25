-- CALENDAR-TABLES-LEGACY: 옛 캘린더 표와 새 표(V20261026_0700)가 같은지 본다. 어긋난 행마다 한 줄, 같으면 0행이다.
-- 시험(CalendarConnectionsMigrationTest)과 운영 점검이 같은 문장을 쓴다. A2로 넘어가기 전에 운영에서 0행이어야 한다.
SELECT 'read_only' AS mismatch, s.id::text AS row_key
FROM schedules s
WHERE s.read_only IS DISTINCT FROM (s.source = 'IMPORTED')

UNION ALL
SELECT 'device pair missing link', s.id::text
FROM schedules s
WHERE s.external_calendar_provider IS NOT NULL
  AND s.external_calendar_event_id IS NOT NULL
  AND NOT EXISTS (SELECT 1
                  FROM calendar_event_links l
                           JOIN calendar_connections c ON c.id = l.connection_id
                  WHERE l.schedule_id = s.id
                    AND c.reader = 'DEVICE'
                    AND c.user_id = s.user_id
                    AND c.provider_key = s.external_calendar_provider
                    AND l.external_event_id = s.external_calendar_event_id
                    AND l.state = 'LINKED'
                    AND l.origin = CASE WHEN s.external_calendar_imported THEN 'IMPORTED' ELSE 'EXPORTED' END)

UNION ALL
SELECT 'device link without pair', l.id::text
FROM calendar_event_links l
         JOIN calendar_connections c ON c.id = l.connection_id
WHERE c.reader = 'DEVICE'
  AND NOT EXISTS (SELECT 1
                  FROM schedules s
                  WHERE s.id = l.schedule_id
                    AND s.user_id = c.user_id
                    AND s.external_calendar_provider = c.provider_key
                    AND s.external_calendar_event_id = l.external_event_id)

UNION ALL
SELECT 'server link missing', o.id::text
FROM calendar_sync_links o
         JOIN calendar_connections c
              ON c.user_id = o.user_id AND c.provider_key = o.provider_key AND c.reader = 'SERVER'
WHERE NOT EXISTS (SELECT 1
                  FROM calendar_event_links l
                  WHERE l.id = o.id
                    AND l.connection_id = c.id
                    AND l.schedule_id = o.schedule_id
                    AND l.external_calendar_id IS NOT DISTINCT FROM o.external_calendar_id
                    AND l.external_event_id = o.external_event_id
                    AND l.remote_version IS NOT DISTINCT FROM o.remote_version
                    AND l.origin = 'IMPORTED'
                    AND l.state = 'LINKED')

UNION ALL
SELECT 'server link without old row', l.id::text
FROM calendar_event_links l
         JOIN calendar_connections c ON c.id = l.connection_id
WHERE c.reader = 'SERVER'
  AND l.state = 'LINKED'
  AND NOT EXISTS (SELECT 1 FROM calendar_sync_links o WHERE o.id = l.id)

UNION ALL
SELECT 'skipped missing', k.account_id::text || '/' || k.external_event_id
FROM calendar_import_skipped_events k
WHERE NOT EXISTS (SELECT 1
                  FROM calendar_event_links l
                  WHERE l.connection_id = k.account_id
                    AND l.external_event_id = k.external_event_id
                    AND l.state = 'SKIPPED'
                    AND l.remote_version IS NOT DISTINCT FROM k.remote_version)

UNION ALL
SELECT 'skipped without old row', l.id::text
FROM calendar_event_links l
WHERE l.state = 'SKIPPED'
  AND NOT EXISTS (SELECT 1
                  FROM calendar_import_skipped_events k
                  WHERE k.account_id = l.connection_id AND k.external_event_id = l.external_event_id)

UNION ALL
SELECT 'account mismatch', a.id::text
FROM calendar_import_accounts a
WHERE NOT EXISTS (SELECT 1
                  FROM calendar_connections c
                  WHERE c.id = a.id
                    AND c.user_id = a.user_id
                    AND c.provider_key = a.provider_key
                    AND c.reader = 'SERVER'
                    AND c.direction = 'IMPORT_ONLY'
                    AND c.status = a.status
                    AND c.account_label = a.username
                    AND c.credential_kind = 'APP_PASSWORD'
                    AND c.credential_enc IS NOT DISTINCT FROM a.password_enc
                    AND c.connected_at = a.connected_at
                    AND c.last_synced_at IS NOT DISTINCT FROM a.last_synced_at
                    AND c.sync_claimed_until IS NOT DISTINCT FROM a.sync_claimed_until
                    AND c.other_event_count IS NOT DISTINCT FROM a.other_calendar_event_count)
   OR NOT EXISTS (SELECT 1
                  FROM calendar_connection_calendars k
                  WHERE k.connection_id = a.id AND k.external_calendar_id = a.calendar_url AND k.name = a.calendar_name)
   OR (SELECT count(*) FROM calendar_connection_calendars k WHERE k.connection_id = a.id) <> 1

UNION ALL
SELECT 'server connection without account', c.id::text
FROM calendar_connections c
WHERE c.reader = 'SERVER'
  AND NOT EXISTS (SELECT 1 FROM calendar_import_accounts a WHERE a.id = c.id)

UNION ALL
SELECT 'sync state mismatch', s.user_id::text || '/' || s.provider_key
FROM calendar_sync_states s
WHERE NOT EXISTS (SELECT 1
                  FROM calendar_connections c
                  WHERE c.user_id = s.user_id
                    AND c.provider_key = s.provider_key
                    AND c.reader = 'DEVICE'
                    AND c.generation = s.generation
                    AND c.disconnected_at IS NOT DISTINCT FROM s.disconnected_at)

UNION ALL
SELECT 'identity mismatch', i.user_id::text
FROM calendar_sync_identities i
WHERE NOT EXISTS (SELECT 1
                  FROM calendar_connections c
                  WHERE c.user_id = i.user_id
                    AND c.provider_key = 'apple_local'
                    AND c.reader = 'DEVICE'
                    AND c.mark_secret = i.secret)

UNION ALL
SELECT 'device connection state without old row', c.id::text
FROM calendar_connections c
WHERE c.reader = 'DEVICE'
  AND (c.generation <> 0 OR c.disconnected_at IS NOT NULL)
  AND NOT EXISTS (SELECT 1
                  FROM calendar_sync_states s
                  WHERE s.user_id = c.user_id AND s.provider_key = c.provider_key)

UNION ALL
SELECT 'mark secret without old row', c.id::text
FROM calendar_connections c
WHERE c.mark_secret IS NOT NULL
  AND NOT EXISTS (SELECT 1
                  FROM calendar_sync_identities i
                  WHERE i.user_id = c.user_id AND c.provider_key = 'apple_local' AND c.reader = 'DEVICE')

UNION ALL
SELECT 'drift', d.source || ':' || d.row_key
FROM calendar_migration_drift d;
