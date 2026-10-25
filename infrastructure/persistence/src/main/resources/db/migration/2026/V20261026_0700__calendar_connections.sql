-- 캘린더 연동 표 재설계 1단계(A1): 새 표를 만들고 지금 데이터로 채운 뒤, 옛 표에 쓰는 모든 길이 새 표에도 비치게 한다.
-- 설계: ~/temp/omnime/plan/2026-10-26/calendar-tables-redesign-2026-10-26.html
--
-- 지금은 "이 일정이 바깥 캘린더의 어느 일정과 이어져 있나"를 연동마다 다른 곳에 적는다 — 아이폰은 schedules.external_calendar_*,
-- 네이버는 calendar_sync_links와 schedules.source_*. 연결 상태도 calendar_import_accounts·calendar_sync_states·
-- calendar_sync_identities로 갈려 있다. 이것을 연결 표·캘린더 표·이음 표 셋으로 모은다.
--
-- **이 단계는 더하기만 한다.** 코드는 지금처럼 옛 표를 읽고 쓰고, 새 표는 아무도 읽지 않는다. 1.11.x 앱과 지금 서버가 그대로
-- 돈다. 옛 표 → 새 표 맞추기는 아래 트리거가 같은 트랜잭션에서 한다 — 옛 표에 쓰는 길이 서버 곳곳에 흩어져 있어 코드마다
-- 붙이면 하나를 빠뜨리는 순간 새 표가 어긋난다. 다음 단계(A2)에서 코드가 새 표를 기준으로 삼으면 트리거의 방향을 뒤집고,
-- 1.12.0 출시 뒤(B) 옛 표·옛 칸·트리거를 지운다.
--
-- CALENDAR-TABLES-LEGACY: 옮기는 동안만 있는 것에 이 표시를 단다. B에서 이 표시로 찾아 지운다.

-- 사람 × 캘린더 연동 하나. reader는 누가 바깥 캘린더를 읽는가(DEVICE: 앱이 EventKit으로, SERVER: 서버가 CalDAV 등으로),
-- direction은 가져온 일정을 고칠 수 있는가(IMPORT_ONLY: 고칠 수 없음, TWO_WAY: 양쪽으로 맞춤).
-- status는 서버가 읽는 연동만 갖는다 — 기기 연동이 켜졌는지는 기기만 안다. 서버는 끄기 세대만 들고 있다.
CREATE TABLE calendar_connections (
    id                 UUID PRIMARY KEY,
    user_id            UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    provider_key       VARCHAR(32)  NOT NULL REFERENCES integration_providers (provider_key),
    reader             VARCHAR(16)  NOT NULL CHECK (reader IN ('DEVICE', 'SERVER')),
    direction          VARCHAR(16)  NOT NULL CHECK (direction IN ('IMPORT_ONLY', 'TWO_WAY')),
    status             VARCHAR(32),
    account_label      VARCHAR(255),
    credential_kind    VARCHAR(16) CHECK (credential_kind IN ('APP_PASSWORD', 'OAUTH')),
    -- 앱이 AES-256-GCM으로 잠근 봉투(calendar_import_accounts.password_enc와 같은 모양·같은 열쇠). 옮길 때 그대로 복사한다.
    credential_enc     BYTEA,
    mark_secret        VARCHAR(64),
    generation         BIGINT       NOT NULL DEFAULT 0,
    connected_at       TIMESTAMPTZ  NOT NULL,
    disconnected_at    TIMESTAMPTZ,
    last_synced_at     TIMESTAMPTZ,
    sync_claimed_until TIMESTAMPTZ,
    other_event_count  INTEGER,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at         TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    UNIQUE (user_id, provider_key),
    CHECK ((reader = 'SERVER') = (status IS NOT NULL))
);

-- 연결 안의 바깥 캘린더. 네이버는 하나, 구글·CalDAV는 여럿. 기기 연동은 캘린더를 기기만 알아 행이 없다.
CREATE TABLE calendar_connection_calendars (
    connection_id        UUID          NOT NULL REFERENCES calendar_connections (id) ON DELETE CASCADE,
    external_calendar_id VARCHAR(1024) NOT NULL,
    name                 VARCHAR(255)  NOT NULL,
    imports              BOOLEAN       NOT NULL DEFAULT TRUE,
    is_export_target     BOOLEAN       NOT NULL DEFAULT FALSE,
    PRIMARY KEY (connection_id, external_calendar_id)
);

-- 우리 일정 ↔ 바깥 일정 하나. 이음이 적히는 유일한 자리다.
--   origin  IMPORTED: 바깥이 원본(가져온 일정) / EXPORTED: 우리가 원본(내보낸 사본). 만들 때 정해지고 바뀌지 않는다.
--   state   LINKED: 이어져 있음 / SKIPPED: 봤지만 가져오지 않음(일정 없음 — calendar_import_skipped_events를 흡수)
CREATE TABLE calendar_event_links (
    id                   UUID PRIMARY KEY,
    connection_id        UUID          NOT NULL REFERENCES calendar_connections (id) ON DELETE CASCADE,
    schedule_id          UUID REFERENCES schedules (id) ON DELETE CASCADE,
    external_calendar_id VARCHAR(1024),
    external_event_id    VARCHAR(1024) NOT NULL,
    origin               VARCHAR(16)   NOT NULL CHECK (origin IN ('IMPORTED', 'EXPORTED')),
    state                VARCHAR(16)   NOT NULL CHECK (state IN ('LINKED', 'SKIPPED')),
    remote_version       VARCHAR(255),
    last_synced_at       TIMESTAMPTZ   NOT NULL,
    created_at           TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    updated_at           TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    UNIQUE (connection_id, external_event_id),
    UNIQUE (connection_id, schedule_id),
    CHECK ((state = 'LINKED') = (schedule_id IS NOT NULL))
);

CREATE INDEX idx_calendar_event_links_schedule ON calendar_event_links (schedule_id);

-- 고칠 수 없는 일정. 지금은 source = 'IMPORTED'와 같은 뜻이고, 거르는 11곳이 A2에서 이 칸으로 옮겨 온다.
-- 1.12.0 뒤 source 값이 CALENDAR로 정리되면 "캘린더에서 왔다"와 "고칠 수 없다"가 갈린다.
ALTER TABLE schedules
    ADD COLUMN read_only BOOLEAN NOT NULL DEFAULT FALSE;

-- ── 지금 데이터로 채우기 ────────────────────────────────────────────────────────────────────────────

UPDATE schedules SET read_only = TRUE WHERE source = 'IMPORTED';

-- 네이버 예약: 계정 행 하나가 연결 하나. 같은 id를 쓴다 — 트리거가 계정 행을 바로 연결 행으로 찾는다.
INSERT INTO calendar_connections (id, user_id, provider_key, reader, direction, status, account_label,
                                  credential_kind, credential_enc, connected_at, last_synced_at,
                                  sync_claimed_until, other_event_count, created_at, updated_at)
SELECT a.id, a.user_id, a.provider_key, 'SERVER', 'IMPORT_ONLY', a.status, a.username,
       'APP_PASSWORD', a.password_enc, a.connected_at, a.last_synced_at,
       a.sync_claimed_until, a.other_calendar_event_count, a.created_at, a.updated_at
FROM calendar_import_accounts a;

INSERT INTO calendar_connection_calendars (connection_id, external_calendar_id, name)
SELECT a.id, a.calendar_url, a.calendar_name
FROM calendar_import_accounts a;

-- 아이폰 캘린더: 끄기 세대·서명 비밀값·짝 중 하나라도 있는 사람마다 한 행. 비밀값은 그대로 옮긴다 — 값이 바뀌면 이미 남긴
-- 표식을 알아보지 못한다. 서명 비밀값은 내보내는 연동이 아이폰뿐이라 apple_local에 붙인다.
-- calendar_sync_states.provider_key와 짝 칸은 제공자 목록에 묶여 있지 않다. 목록에 없는 키는 옮기지 않는다 — 옮기면 FK에
-- 걸려 배포가 멈춘다. 옮기지 못한 행은 대조 조회(parity)에 어긋남으로 드러난다.
INSERT INTO calendar_connections (id, user_id, provider_key, reader, direction, connected_at)
SELECT gen_random_uuid(), touched.user_id, touched.provider_key, 'DEVICE', 'TWO_WAY', NOW()
FROM (SELECT user_id, provider_key FROM calendar_sync_states
      UNION
      SELECT user_id, 'apple_local' FROM calendar_sync_identities
      UNION
      SELECT user_id, external_calendar_provider FROM schedules
      WHERE external_calendar_provider IS NOT NULL
        AND external_calendar_event_id IS NOT NULL) touched
WHERE EXISTS (SELECT 1 FROM integration_providers p WHERE p.provider_key = touched.provider_key)
ON CONFLICT (user_id, provider_key) DO NOTHING;

UPDATE calendar_connections c
SET generation = s.generation, disconnected_at = s.disconnected_at
FROM calendar_sync_states s
WHERE c.user_id = s.user_id AND c.provider_key = s.provider_key AND c.reader = 'DEVICE';

UPDATE calendar_connections c
SET mark_secret = i.secret
FROM calendar_sync_identities i
WHERE c.user_id = i.user_id AND c.provider_key = 'apple_local';

-- 네이버 이음. 같은 id를 쓴다 — 트리거가 옛 행을 바로 새 행으로 찾는다. 계정이 없는 옛 행(끊는 도중 남은 것)은 옮기지 않는다.
-- 채우기는 새 표의 제약에 걸리는 행(같은 일정을 가리키는 옛 이음 둘 등)을 건너뛴다 — 배포가 멈추지 않게. 건너뛴 행은 대조
-- 조회(parity)에 어긋남으로 드러나고, 배포 전 점검(precheck)이 미리 센다.
INSERT INTO calendar_event_links (id, connection_id, schedule_id, external_calendar_id, external_event_id, origin,
                                  state, remote_version, last_synced_at, created_at, updated_at)
SELECT l.id, c.id, l.schedule_id, l.external_calendar_id, l.external_event_id, 'IMPORTED',
       'LINKED', l.remote_version, l.last_synced_at, l.created_at, l.updated_at
FROM calendar_sync_links l
         JOIN calendar_connections c
              ON c.user_id = l.user_id AND c.provider_key = l.provider_key AND c.reader = 'SERVER'
ORDER BY l.created_at, l.id
ON CONFLICT DO NOTHING;

INSERT INTO calendar_event_links (id, connection_id, external_event_id, origin, state, remote_version, last_synced_at)
SELECT gen_random_uuid(), k.account_id, k.external_event_id, 'IMPORTED', 'SKIPPED', k.remote_version, NOW()
FROM calendar_import_skipped_events k
ON CONFLICT DO NOTHING;

-- 아이폰 짝. 9/27 전 짝은 방향을 몰라 external_calendar_imported가 거짓이다 — EXPORTED로 둔다(지우지 않는 쪽, 1.12.0 앱이
-- 바로잡는다).
INSERT INTO calendar_event_links (id, connection_id, schedule_id, external_event_id, origin, state, last_synced_at,
                                  created_at, updated_at)
SELECT gen_random_uuid(), c.id, s.id, s.external_calendar_event_id,
       CASE WHEN s.external_calendar_imported THEN 'IMPORTED' ELSE 'EXPORTED' END,
       'LINKED', s.updated_at, s.updated_at, s.updated_at
FROM schedules s
         JOIN calendar_connections c
              ON c.user_id = s.user_id AND c.provider_key = s.external_calendar_provider AND c.reader = 'DEVICE'
WHERE s.external_calendar_event_id IS NOT NULL
ON CONFLICT DO NOTHING;

-- ── 옛 표 → 새 표 맞추기 (CALENDAR-TABLES-LEGACY) ──────────────────────────────────────────────────
--
-- **맞추기가 실패해도 옛 쓰기는 성공한다.** 지금 돌고 있는 서버와 1.11.x 앱이 기준이다. 옛 표에서는 되던 상태가 새 표의 제약에
-- 걸려도(모르는 제공자 키, 같은 일정을 가리키는 이음 둘) 일정 저장이 실패하면 안 된다. 그래서 각 트리거는 오류를 받아
-- calendar_migration_drift에 남기고 넘어간다. A2로 넘어가기 전에 이 표가 비어 있고, 대조 조회가 옛 표와 새 표가 같다고
-- 답해야 한다. 기록에는 id와 오류 문장만 남긴다 — 일정 내용·자격 같은 값은 남기지 않는다.

CREATE TABLE calendar_migration_drift (
    id          BIGSERIAL PRIMARY KEY,
    happened_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    source      VARCHAR(64) NOT NULL,
    row_key     TEXT        NOT NULL,
    error       TEXT        NOT NULL
);

-- read_only는 source를 따른다. 엔티티가 이 칸을 모르므로 저장할 때마다 여기서 채운다. 비교 하나라 실패할 일이 없다.
CREATE FUNCTION legacy_schedule_read_only() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    NEW.read_only := COALESCE(NEW.source = 'IMPORTED', FALSE);
    RETURN NEW;
END;
$$;

CREATE TRIGGER legacy_schedules_read_only
    BEFORE INSERT OR UPDATE OF source ON schedules
    FOR EACH ROW
EXECUTE FUNCTION legacy_schedule_read_only();

-- 기기 연동 행이 없으면 만든다. 짝·세대·비밀값 중 무엇이 먼저 와도 같은 행으로 모인다. 제공자 목록에 없는 키면 NULL.
CREATE FUNCTION legacy_device_connection(p_user UUID, p_provider VARCHAR) RETURNS UUID
    LANGUAGE plpgsql AS
$$
DECLARE
    found UUID;
BEGIN
    IF NOT EXISTS (SELECT 1 FROM integration_providers WHERE provider_key = p_provider) THEN
        RETURN NULL;
    END IF;
    INSERT INTO calendar_connections (id, user_id, provider_key, reader, direction, connected_at)
    VALUES (gen_random_uuid(), p_user, p_provider, 'DEVICE', 'TWO_WAY', NOW())
    ON CONFLICT (user_id, provider_key) DO NOTHING;
    SELECT id INTO found FROM calendar_connections
    WHERE user_id = p_user AND provider_key = p_provider AND reader = 'DEVICE';
    RETURN found;
END;
$$;

-- 아이폰 짝(schedules.external_calendar_*) → 이음. 짝이 붙고 풀리고 바뀌고, 일정의 주인이 바뀌는(모임 넘기기) 모든 길.
-- 같은 바깥 일정을 다시 적는 것이면 이음을 그대로 두고 방향만 맞춘다. 일정이 지워지면 이음은 FK가 함께 지운다.
CREATE FUNCTION legacy_schedule_pair() RETURNS trigger
    LANGUAGE plpgsql AS
$$
DECLARE
    target UUID;
BEGIN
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

CREATE TRIGGER legacy_schedules_pair
    AFTER INSERT OR UPDATE OF user_id, external_calendar_provider, external_calendar_event_id, external_calendar_imported
    ON schedules
    FOR EACH ROW
EXECUTE FUNCTION legacy_schedule_pair();

-- 끄기 세대 → 기기 연동. 세대 행이 지워지면 처음 상태(세대 0)로 돌린다.
CREATE FUNCTION legacy_sync_state() RETURNS trigger
    LANGUAGE plpgsql AS
$$
DECLARE
    target UUID;
BEGIN
    BEGIN
        IF TG_OP = 'DELETE' THEN
            UPDATE calendar_connections
            SET generation = 0, disconnected_at = NULL, updated_at = NOW()
            WHERE user_id = OLD.user_id AND provider_key = OLD.provider_key AND reader = 'DEVICE';
            RETURN NULL;
        END IF;
        target := legacy_device_connection(NEW.user_id, NEW.provider_key);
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

CREATE TRIGGER legacy_calendar_sync_states
    AFTER INSERT OR UPDATE OR DELETE ON calendar_sync_states
    FOR EACH ROW
EXECUTE FUNCTION legacy_sync_state();

-- 서명 비밀값 → 아이폰 연동. 내보내는 연동이 아이폰뿐이라 apple_local에 붙인다. 탈퇴 익명화가 비밀값 행을 지우면 함께 비운다.
CREATE FUNCTION legacy_sync_identity() RETURNS trigger
    LANGUAGE plpgsql AS
$$
DECLARE
    target UUID;
BEGIN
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

CREATE TRIGGER legacy_calendar_sync_identities
    AFTER INSERT OR UPDATE OR DELETE ON calendar_sync_identities
    FOR EACH ROW
EXECUTE FUNCTION legacy_sync_identity();

-- 네이버 계정 → 연결·캘린더. 같은 id. 계정을 지우면 연결이 지워지고 이음·캘린더는 FK가 함께 지운다.
CREATE FUNCTION legacy_import_account() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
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

CREATE TRIGGER legacy_calendar_import_accounts
    AFTER INSERT OR UPDATE OR DELETE ON calendar_import_accounts
    FOR EACH ROW
EXECUTE FUNCTION legacy_import_account();

-- 네이버 이음(calendar_sync_links) → 이음. 같은 id. 서버가 읽는 연동의 행만 옮긴다 — 앱이 쓰지 않는 링크 API로 들어온
-- 아이폰 행은 짝(schedules)이 이미 옮기고 있다. 계정이 없으면(끊는 도중) 옮기지 않는다.
CREATE FUNCTION legacy_sync_link() RETURNS trigger
    LANGUAGE plpgsql AS
$$
DECLARE
    target UUID;
BEGIN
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

CREATE TRIGGER legacy_calendar_sync_links
    AFTER INSERT OR UPDATE OR DELETE ON calendar_sync_links
    FOR EACH ROW
EXECUTE FUNCTION legacy_sync_link();

-- 안 가져온 예약 → SKIPPED 이음. 이미 이어진 예약이면 그대로 둔다.
CREATE FUNCTION legacy_skipped_event() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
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

CREATE TRIGGER legacy_calendar_import_skipped_events
    AFTER INSERT OR UPDATE OR DELETE ON calendar_import_skipped_events
    FOR EACH ROW
EXECUTE FUNCTION legacy_skipped_event();
