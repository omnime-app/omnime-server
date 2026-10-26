-- 캘린더 연동 표 재설계 2단계(A2) 준비: 두 표를 양쪽으로 맞춘다.
-- 설계: ~/temp/omnime/plan/2026-10-26/calendar-tables-redesign-2026-10-26.html (10절)
--
-- A2에서 저장 어댑터가 새 표(calendar_connections·calendar_connection_calendars·calendar_event_links)를 기준으로 읽고 쓴다.
-- 그동안 옛 표도 같은 트랜잭션에서 맞춰 둔다(double write) — A1 서버로 되돌려도 옛 표가 맞아 있어야 하고, 1.11.x 앱이 쓰는
-- 길은 옛 API 그대로다. 그래서:
--   옛 → 새 (V20261026_0700, A1)  그대로 둔다. 아직 옛 표에 쓰는 길이 남아 있어도 새 표에 비친다.
--   새 → 옛 (이 파일)              새로 더한다. 어댑터가 새 표에 쓴 것을 옛 표에 비춘다.
--
-- **서로를 다시 부르지 않는다.** 맞추기 트리거가 쓴 행에서 다시 불린 트리거는 깊이(pg_trigger_depth)가 2 이상이라 건너뛴다.
-- 같은 이유로 외래 키가 함께 지우는 행(일정·사람·연결을 지울 때)도 건너뛰는데, 그 행들은 양쪽 표가 각자 외래 키로 지우거나
-- 위 단계의 트리거가 직접 지운다(연결을 지우면 옛 계정·옛 이음을 여기서 지운다).
--
-- 맞추기가 실패해도 원래 쓰기는 성공하고 calendar_migration_drift에 id와 오류만 남는다(A1과 같음).
--
-- CALENDAR-TABLES-LEGACY: 이 파일의 함수·트리거는 모두 B에서 지운다.

-- 맞출 때가 된 서버 연결(네이버)을 오래 맞추지 않은 순으로 찾는다. 옛 idx_calendar_import_accounts_due와 같은 일.
CREATE INDEX idx_calendar_connections_due
    ON calendar_connections (last_synced_at NULLS FIRST)
    WHERE reader = 'SERVER' AND status = 'CONNECTED';

-- ── 옛 → 새: 반대 방향이 쓴 행은 건너뛴다 (본문은 V20261026_0700 그대로) ──────────────────────────

CREATE OR REPLACE FUNCTION legacy_schedule_pair() RETURNS trigger
    LANGUAGE plpgsql AS
$$
DECLARE
    target UUID;
BEGIN
    -- 반대 방향 맞추기가 쓴 것이다. 다시 비추면 끝없이 돈다.
    IF pg_trigger_depth() > 1 THEN
        RETURN NULL;
    END IF;
    -- 엔티티 저장은 짝이 그대로여도 이 칸들을 다시 적는다. 바뀐 것이 없으면 아무것도 하지 않는다(대부분의 저장).
    IF TG_OP = 'UPDATE'
        AND NEW.user_id IS NOT DISTINCT FROM OLD.user_id
        AND NEW.external_calendar_provider IS NOT DISTINCT FROM OLD.external_calendar_provider
        AND NEW.external_calendar_event_id IS NOT DISTINCT FROM OLD.external_calendar_event_id
        AND NEW.external_calendar_imported IS NOT DISTINCT FROM OLD.external_calendar_imported THEN
        RETURN NULL;
    END IF;
    IF TG_OP = 'INSERT' AND (NEW.external_calendar_provider IS NULL OR NEW.external_calendar_event_id IS NULL) THEN
        RETURN NULL;
    END IF;
    BEGIN
        IF TG_OP = 'UPDATE' THEN
            DELETE FROM calendar_event_links l
            USING calendar_connections c
            WHERE l.schedule_id = OLD.id AND l.connection_id = c.id AND c.reader = 'DEVICE'
              AND (NEW.external_calendar_event_id IS NULL
                   OR c.user_id <> NEW.user_id
                   OR c.provider_key IS DISTINCT FROM NEW.external_calendar_provider
                   OR l.external_event_id <> NEW.external_calendar_event_id);
        END IF;
        IF NEW.external_calendar_provider IS NULL OR NEW.external_calendar_event_id IS NULL THEN
            RETURN NULL;
        END IF;
        target := legacy_device_connection(NEW.user_id, NEW.external_calendar_provider);
        IF target IS NULL THEN
            RAISE EXCEPTION 'unknown provider %', NEW.external_calendar_provider;
        END IF;
        INSERT INTO calendar_event_links (id, connection_id, schedule_id, external_event_id, origin, state,
                                          last_synced_at)
        VALUES (gen_random_uuid(), target, NEW.id, NEW.external_calendar_event_id,
                CASE WHEN NEW.external_calendar_imported THEN 'IMPORTED' ELSE 'EXPORTED' END, 'LINKED', NOW())
        ON CONFLICT (connection_id, schedule_id) DO UPDATE
            SET origin     = EXCLUDED.origin,
                updated_at = NOW();
    EXCEPTION WHEN OTHERS THEN
        INSERT INTO calendar_migration_drift (source, row_key, error)
        VALUES ('schedules.pair', NEW.id::text, SQLERRM);
    END;
    RETURN NULL;
END;
$$;

CREATE OR REPLACE FUNCTION legacy_sync_state() RETURNS trigger
    LANGUAGE plpgsql AS
$$
DECLARE
    target UUID;
BEGIN
    -- 반대 방향 맞추기가 쓴 것이다. 다시 비추면 끝없이 돈다.
    IF pg_trigger_depth() > 1 THEN
        RETURN NULL;
    END IF;
    BEGIN
        IF TG_OP = 'DELETE' THEN
            UPDATE calendar_connections
            SET generation = 0, disconnected_at = NULL, updated_at = NOW()
            WHERE user_id = OLD.user_id AND provider_key = OLD.provider_key;
            RETURN NULL;
        END IF;
        -- 끄기 API는 캘린더 제공자면 무엇이든 받는다. 네이버처럼 서버 연결이 이미 있으면 그 행에 둔다.
        SELECT id INTO target FROM calendar_connections
        WHERE user_id = NEW.user_id AND provider_key = NEW.provider_key;
        IF target IS NULL THEN
            target := legacy_device_connection(NEW.user_id, NEW.provider_key);
        END IF;
        IF target IS NULL THEN
            RAISE EXCEPTION 'unknown provider %', NEW.provider_key;
        END IF;
        UPDATE calendar_connections
        SET generation = NEW.generation, disconnected_at = NEW.disconnected_at, updated_at = NOW()
        WHERE id = target;
    EXCEPTION WHEN OTHERS THEN
        INSERT INTO calendar_migration_drift (source, row_key, error)
        VALUES ('calendar_sync_states',
                COALESCE(NEW.user_id, OLD.user_id)::text || '/' || COALESCE(NEW.provider_key, OLD.provider_key), SQLERRM);
    END;
    RETURN NULL;
END;
$$;

CREATE OR REPLACE FUNCTION legacy_sync_identity() RETURNS trigger
    LANGUAGE plpgsql AS
$$
DECLARE
    target UUID;
BEGIN
    -- 반대 방향 맞추기가 쓴 것이다. 다시 비추면 끝없이 돈다.
    IF pg_trigger_depth() > 1 THEN
        RETURN NULL;
    END IF;
    BEGIN
        IF TG_OP = 'DELETE' THEN
            UPDATE calendar_connections
            SET mark_secret = NULL, updated_at = NOW()
            WHERE user_id = OLD.user_id AND provider_key = 'apple_local' AND reader = 'DEVICE';
            RETURN NULL;
        END IF;
        target := legacy_device_connection(NEW.user_id, 'apple_local');
        UPDATE calendar_connections SET mark_secret = NEW.secret, updated_at = NOW() WHERE id = target;
    EXCEPTION WHEN OTHERS THEN
        INSERT INTO calendar_migration_drift (source, row_key, error)
        VALUES ('calendar_sync_identities', COALESCE(NEW.user_id, OLD.user_id)::text, SQLERRM);
    END;
    RETURN NULL;
END;
$$;

CREATE OR REPLACE FUNCTION legacy_import_account() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    -- 반대 방향 맞추기가 쓴 것이다. 다시 비추면 끝없이 돈다.
    IF pg_trigger_depth() > 1 THEN
        RETURN NULL;
    END IF;
    BEGIN
        IF TG_OP = 'DELETE' THEN
            DELETE FROM calendar_connections WHERE id = OLD.id;
            RETURN NULL;
        END IF;
        INSERT INTO calendar_connections (id, user_id, provider_key, reader, direction, status, account_label,
                                          credential_kind, credential_enc, connected_at, last_synced_at,
                                          sync_claimed_until, other_event_count, created_at, updated_at)
        VALUES (NEW.id, NEW.user_id, NEW.provider_key, 'SERVER', 'IMPORT_ONLY', NEW.status, NEW.username,
                'APP_PASSWORD', NEW.password_enc, NEW.connected_at, NEW.last_synced_at,
                NEW.sync_claimed_until, NEW.other_calendar_event_count, NEW.created_at, NEW.updated_at)
        ON CONFLICT (id) DO UPDATE
            SET status             = EXCLUDED.status,
                account_label      = EXCLUDED.account_label,
                credential_enc     = EXCLUDED.credential_enc,
                connected_at       = EXCLUDED.connected_at,
                last_synced_at     = EXCLUDED.last_synced_at,
                sync_claimed_until = EXCLUDED.sync_claimed_until,
                other_event_count  = EXCLUDED.other_event_count,
                updated_at         = EXCLUDED.updated_at;
        DELETE FROM calendar_connection_calendars
        WHERE connection_id = NEW.id AND external_calendar_id <> NEW.calendar_url;
        INSERT INTO calendar_connection_calendars (connection_id, external_calendar_id, name)
        VALUES (NEW.id, NEW.calendar_url, NEW.calendar_name)
        ON CONFLICT (connection_id, external_calendar_id) DO UPDATE SET name = EXCLUDED.name;
    EXCEPTION WHEN OTHERS THEN
        INSERT INTO calendar_migration_drift (source, row_key, error)
        VALUES ('calendar_import_accounts', COALESCE(NEW.id, OLD.id)::text, SQLERRM);
    END;
    RETURN NULL;
END;
$$;

CREATE OR REPLACE FUNCTION legacy_sync_link() RETURNS trigger
    LANGUAGE plpgsql AS
$$
DECLARE
    target UUID;
BEGIN
    -- 반대 방향 맞추기가 쓴 것이다. 다시 비추면 끝없이 돈다.
    IF pg_trigger_depth() > 1 THEN
        RETURN NULL;
    END IF;
    BEGIN
        IF TG_OP = 'DELETE' THEN
            DELETE FROM calendar_event_links WHERE id = OLD.id;
            RETURN NULL;
        END IF;
        SELECT id INTO target FROM calendar_connections
        WHERE user_id = NEW.user_id AND provider_key = NEW.provider_key AND reader = 'SERVER';
        IF target IS NULL THEN
            RETURN NULL;
        END IF;
        DELETE FROM calendar_event_links
        WHERE connection_id = target AND external_event_id = NEW.external_event_id AND state = 'SKIPPED';
        INSERT INTO calendar_event_links (id, connection_id, schedule_id, external_calendar_id, external_event_id,
                                          origin, state, remote_version, last_synced_at, created_at, updated_at)
        VALUES (NEW.id, target, NEW.schedule_id, NEW.external_calendar_id, NEW.external_event_id, 'IMPORTED',
                'LINKED', NEW.remote_version, NEW.last_synced_at, NEW.created_at, NEW.updated_at)
        ON CONFLICT (id) DO UPDATE
            SET schedule_id          = EXCLUDED.schedule_id,
                external_calendar_id = EXCLUDED.external_calendar_id,
                external_event_id    = EXCLUDED.external_event_id,
                remote_version       = EXCLUDED.remote_version,
                last_synced_at       = EXCLUDED.last_synced_at,
                updated_at           = EXCLUDED.updated_at;
    EXCEPTION WHEN OTHERS THEN
        INSERT INTO calendar_migration_drift (source, row_key, error)
        VALUES ('calendar_sync_links', COALESCE(NEW.id, OLD.id)::text, SQLERRM);
    END;
    RETURN NULL;
END;
$$;

CREATE OR REPLACE FUNCTION legacy_skipped_event() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    -- 반대 방향 맞추기가 쓴 것이다. 다시 비추면 끝없이 돈다.
    IF pg_trigger_depth() > 1 THEN
        RETURN NULL;
    END IF;
    BEGIN
        IF TG_OP <> 'INSERT' THEN
            DELETE FROM calendar_event_links
            WHERE connection_id = OLD.account_id AND external_event_id = OLD.external_event_id
              AND state = 'SKIPPED';
        END IF;
        IF TG_OP = 'DELETE' THEN
            RETURN NULL;
        END IF;
        INSERT INTO calendar_event_links (id, connection_id, external_event_id, origin, state, remote_version,
                                          last_synced_at)
        SELECT gen_random_uuid(), NEW.account_id, NEW.external_event_id, 'IMPORTED', 'SKIPPED', NEW.remote_version,
               NOW()
        WHERE EXISTS (SELECT 1 FROM calendar_connections WHERE id = NEW.account_id)
        ON CONFLICT (connection_id, external_event_id) DO NOTHING;
    EXCEPTION WHEN OTHERS THEN
        INSERT INTO calendar_migration_drift (source, row_key, error)
        VALUES ('calendar_import_skipped_events',
                COALESCE(NEW.account_id, OLD.account_id)::text, SQLERRM);
    END;
    RETURN NULL;
END;
$$;

-- ── 새 → 옛 ────────────────────────────────────────────────────────────────────────────────────────

-- 네이버 연결 + 캘린더 → calendar_import_accounts. 옛 계정 행은 캘린더 주소·이름이 비면 안 돼서 캘린더 행이 있어야 만든다 —
-- 연결과 캘린더 중 나중에 들어온 쪽이 계정 행을 완성한다.
CREATE FUNCTION mirror_import_account(p_connection UUID) RETURNS VOID
    LANGUAGE plpgsql AS
$$
BEGIN
    INSERT INTO calendar_import_accounts (id, user_id, provider_key, username, password_enc, calendar_url, calendar_name,
                                          status, connected_at, last_synced_at, sync_claimed_until,
                                          other_calendar_event_count, created_at, updated_at)
    SELECT c.id, c.user_id, c.provider_key, COALESCE(c.account_label, ''), c.credential_enc, k.external_calendar_id,
           k.name, c.status, c.connected_at, c.last_synced_at, c.sync_claimed_until, c.other_event_count,
           c.created_at, c.updated_at
    FROM calendar_connections c
             JOIN LATERAL (SELECT external_calendar_id, name
                           FROM calendar_connection_calendars
                           WHERE connection_id = c.id
                           ORDER BY external_calendar_id
                           LIMIT 1) k ON TRUE
    WHERE c.id = p_connection AND c.reader = 'SERVER'
    ON CONFLICT (id) DO UPDATE
        SET username                   = EXCLUDED.username,
            password_enc               = EXCLUDED.password_enc,
            calendar_url               = EXCLUDED.calendar_url,
            calendar_name              = EXCLUDED.calendar_name,
            status                     = EXCLUDED.status,
            connected_at               = EXCLUDED.connected_at,
            last_synced_at             = EXCLUDED.last_synced_at,
            sync_claimed_until         = EXCLUDED.sync_claimed_until,
            other_calendar_event_count = EXCLUDED.other_calendar_event_count,
            updated_at                 = EXCLUDED.updated_at;
END;
$$;

-- 연결 → 기기 연동이면 끄기 세대·서명 비밀값, 서버 연동이면 네이버 계정. 연결을 지우면 그 연동의 옛 행을 모두 지운다
-- (옛 이음은 계정이 아니라 사람·제공자에 매달려 있어 외래 키가 함께 지우지 않는다).
CREATE FUNCTION mirror_connection() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    IF pg_trigger_depth() > 1 THEN
        RETURN NULL;
    END IF;
    BEGIN
        IF TG_OP = 'DELETE' THEN
            DELETE FROM calendar_sync_states WHERE user_id = OLD.user_id AND provider_key = OLD.provider_key;
            IF OLD.reader = 'DEVICE' THEN
                IF OLD.provider_key = 'apple_local' THEN
                    DELETE FROM calendar_sync_identities WHERE user_id = OLD.user_id;
                END IF;
            ELSE
                DELETE FROM calendar_sync_links WHERE user_id = OLD.user_id AND provider_key = OLD.provider_key;
                DELETE FROM calendar_import_accounts WHERE id = OLD.id;
            END IF;
            RETURN NULL;
        END IF;
        -- 옛 세대 행은 처음 끌 때 생긴다(세대 1부터). 세대 0이고 행도 없으면 만들지 않는다. 끄기 API는 캘린더 제공자면 무엇이든
        -- 받아서 서버 연결에도 세대가 있을 수 있다.
        IF NEW.generation <> 0 OR NEW.disconnected_at IS NOT NULL
            OR EXISTS (SELECT 1 FROM calendar_sync_states
                       WHERE user_id = NEW.user_id AND provider_key = NEW.provider_key) THEN
            INSERT INTO calendar_sync_states (user_id, provider_key, generation, disconnected_at)
            VALUES (NEW.user_id, NEW.provider_key, NEW.generation, NEW.disconnected_at)
            ON CONFLICT (user_id, provider_key) DO UPDATE
                SET generation = EXCLUDED.generation, disconnected_at = EXCLUDED.disconnected_at;
        END IF;
        IF NEW.reader = 'SERVER' THEN
            PERFORM mirror_import_account(NEW.id);
            RETURN NULL;
        END IF;
        IF NEW.provider_key = 'apple_local' THEN
            IF NEW.mark_secret IS NULL THEN
                DELETE FROM calendar_sync_identities WHERE user_id = NEW.user_id;
            ELSE
                INSERT INTO calendar_sync_identities (user_id, secret)
                VALUES (NEW.user_id, NEW.mark_secret)
                ON CONFLICT (user_id) DO UPDATE SET secret = EXCLUDED.secret, updated_at = NOW();
            END IF;
        END IF;
    EXCEPTION WHEN OTHERS THEN
        INSERT INTO calendar_migration_drift (source, row_key, error)
        VALUES ('calendar_connections', COALESCE(NEW.id, OLD.id)::text, SQLERRM);
    END;
    RETURN NULL;
END;
$$;

CREATE TRIGGER mirror_calendar_connections
    AFTER INSERT OR UPDATE OR DELETE ON calendar_connections
    FOR EACH ROW
EXECUTE FUNCTION mirror_connection();

-- 캘린더 → 네이버 계정의 주소·이름.
CREATE FUNCTION mirror_connection_calendar() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    IF pg_trigger_depth() > 1 THEN
        RETURN NULL;
    END IF;
    BEGIN
        PERFORM mirror_import_account(COALESCE(NEW.connection_id, OLD.connection_id));
    EXCEPTION WHEN OTHERS THEN
        INSERT INTO calendar_migration_drift (source, row_key, error)
        VALUES ('calendar_connection_calendars', COALESCE(NEW.connection_id, OLD.connection_id)::text, SQLERRM);
    END;
    RETURN NULL;
END;
$$;

CREATE TRIGGER mirror_calendar_connection_calendars
    AFTER INSERT OR UPDATE OR DELETE ON calendar_connection_calendars
    FOR EACH ROW
EXECUTE FUNCTION mirror_connection_calendar();

-- 이음 → 기기 연동이면 일정의 짝 칸, 서버 연동이면 이어진 것은 calendar_sync_links(같은 id), 건너뛴 것은
-- calendar_import_skipped_events. 바뀌기 전 모양을 먼저 지우고 바뀐 모양을 쓴다.
CREATE FUNCTION mirror_event_link() RETURNS trigger
    LANGUAGE plpgsql AS
$$
DECLARE
    conn calendar_connections%ROWTYPE;
BEGIN
    IF pg_trigger_depth() > 1 THEN
        RETURN NULL;
    END IF;
    BEGIN
        SELECT * INTO conn FROM calendar_connections WHERE id = COALESCE(NEW.connection_id, OLD.connection_id);
        IF NOT FOUND THEN
            RETURN NULL;
        END IF;
        IF TG_OP <> 'INSERT' THEN
            IF conn.reader = 'DEVICE' THEN
                UPDATE schedules
                SET external_calendar_provider = NULL,
                    external_calendar_event_id = NULL,
                    external_calendar_imported = FALSE
                WHERE id = OLD.schedule_id
                  AND external_calendar_provider = conn.provider_key
                  AND external_calendar_event_id = OLD.external_event_id
                  AND (TG_OP = 'DELETE' OR NEW.schedule_id IS DISTINCT FROM OLD.schedule_id
                       OR NEW.external_event_id IS DISTINCT FROM OLD.external_event_id
                       OR NEW.state <> 'LINKED');
            ELSIF OLD.state = 'LINKED' THEN
                DELETE FROM calendar_sync_links
                WHERE id = OLD.id AND (TG_OP = 'DELETE' OR NEW.state <> 'LINKED');
            ELSE
                DELETE FROM calendar_import_skipped_events
                WHERE account_id = conn.id AND external_event_id = OLD.external_event_id
                  AND (TG_OP = 'DELETE' OR NEW.state <> 'SKIPPED'
                       OR NEW.external_event_id IS DISTINCT FROM OLD.external_event_id);
            END IF;
        END IF;
        IF TG_OP = 'DELETE' THEN
            RETURN NULL;
        END IF;
        IF conn.reader = 'DEVICE' THEN
            IF NEW.state = 'LINKED' THEN
                UPDATE schedules
                SET external_calendar_provider = conn.provider_key,
                    external_calendar_event_id = NEW.external_event_id,
                    external_calendar_imported = NEW.origin = 'IMPORTED'
                WHERE id = NEW.schedule_id;
            END IF;
        ELSIF NEW.state = 'LINKED' THEN
            INSERT INTO calendar_sync_links (id, user_id, provider_key, external_calendar_id, external_event_id,
                                             schedule_id, remote_version, last_synced_at, created_at, updated_at)
            VALUES (NEW.id, conn.user_id, conn.provider_key, NEW.external_calendar_id, NEW.external_event_id,
                    NEW.schedule_id, COALESCE(NEW.remote_version, ''), NEW.last_synced_at, NEW.created_at,
                    NEW.updated_at)
            ON CONFLICT (id) DO UPDATE
                SET external_calendar_id = EXCLUDED.external_calendar_id,
                    external_event_id    = EXCLUDED.external_event_id,
                    schedule_id          = EXCLUDED.schedule_id,
                    remote_version       = EXCLUDED.remote_version,
                    last_synced_at       = EXCLUDED.last_synced_at,
                    updated_at           = EXCLUDED.updated_at;
        ELSE
            INSERT INTO calendar_import_skipped_events (account_id, external_event_id, remote_version)
            VALUES (conn.id, NEW.external_event_id, COALESCE(NEW.remote_version, ''))
            ON CONFLICT (account_id, external_event_id) DO UPDATE SET remote_version = EXCLUDED.remote_version;
        END IF;
    EXCEPTION WHEN OTHERS THEN
        INSERT INTO calendar_migration_drift (source, row_key, error)
        VALUES ('calendar_event_links', COALESCE(NEW.id, OLD.id)::text, SQLERRM);
    END;
    RETURN NULL;
END;
$$;

CREATE TRIGGER mirror_calendar_event_links
    AFTER INSERT OR UPDATE OR DELETE ON calendar_event_links
    FOR EACH ROW
EXECUTE FUNCTION mirror_event_link();
