package com.jaeychoi.omnime.infrastructure.persistence.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.infrastructure.persistence.BlankPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;

/**
 * CALENDAR-TABLES-LEGACY: 캘린더 연동 새 표(V20261026_0700). 지금 데이터를 빠짐없이 옮기고, 그 뒤 옛 표에 쓰는 모든 길이 새 표에
 * 비치며, 새 표의 제약에 걸려도 옛 쓰기는 성공하는지 본다. 판정은 운영 점검과 같은 대조 조회({@code calendar-tables/parity.sql})가
 * 0행인지로 한다. 옛 표를 지우는 배포(B)에서 이 시험도 함께 지운다.
 */
@Testcontainers
class CalendarConnectionsMigrationTest {

    private static final MigrationVersion BEFORE = MigrationVersion.fromVersion("20261023.2130");
    private static final String TRIGGERS = "calendar_tables_triggers";
    private static final String APPLE = "apple_local";
    private static final String NAVER = "naver_calendar";

    @Container
    private static final BlankPostgres POSTGRES = new BlankPostgres();

    @BeforeAll
    static void prepare() throws SQLException {
        try (Connection connection = DriverManager.getConnection(
                        POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
                Statement statement = connection.createStatement()) {
            statement.execute("CREATE EXTENSION IF NOT EXISTS vector SCHEMA public");
        }
        migrate(TRIGGERS, MigrationVersion.LATEST);
    }

    @Test
    void movesEveryExistingRowIntoTheNewTables() throws SQLException {
        String schema = "calendar_tables_backfill";
        migrate(schema, BEFORE);
        UUID apple;
        UUID secretOnly;
        UUID naver;
        UUID imported;
        UUID exported;
        UUID booking;
        UUID account;
        UUID link;
        try (Connection connection = connect(schema)) {
            apple = insertUser(connection);
            imported = insertSchedule(connection, apple);
            pair(connection, imported, APPLE, "EK-1", true);
            exported = insertSchedule(connection, apple);
            pair(connection, exported, APPLE, "EK-2", false);
            insertSyncState(connection, apple, 3, OffsetDateTime.parse("2026-10-20T00:00:00Z"));
            insertIdentity(connection, apple, "secret-apple");
            secretOnly = insertUser(connection);
            insertIdentity(connection, secretOnly, "secret-only");

            naver = insertUser(connection);
            account = insertAccount(connection, naver, "CONNECTED");
            booking = insertSchedule(connection, naver);
            setSource(connection, booking, "IMPORTED");
            link = insertSyncLink(connection, naver, booking, "/cal/booking-1.ics", "v1");
            insertSkipped(connection, account, "/cal/booking-2.ics", "v9");
        }

        migrate(schema, MigrationVersion.LATEST);

        try (Connection connection = connect(schema)) {
            assertThat(parityMismatches(connection)).isEmpty();
            assertThat(single(
                            connection,
                            "SELECT reader || '/' || direction FROM calendar_connections WHERE id = ?",
                            account))
                    .isEqualTo("SERVER/IMPORT_ONLY");
            assertThat(single(
                            connection,
                            "SELECT generation || '/' || mark_secret FROM calendar_connections WHERE user_id = ?",
                            apple))
                    .isEqualTo("3/secret-apple");
            assertThat(single(connection, "SELECT mark_secret FROM calendar_connections WHERE user_id = ?", secretOnly))
                    .isEqualTo("secret-only");
            assertThat(originOf(connection, imported)).isEqualTo("IMPORTED");
            assertThat(originOf(connection, exported)).isEqualTo("EXPORTED");
            assertThat(single(connection, "SELECT schedule_id::text FROM calendar_event_links WHERE id = ?", link))
                    .isEqualTo(booking.toString());
            assertThat(single(connection, "SELECT read_only::text FROM schedules WHERE id = ?", booking))
                    .isEqualTo("true");
            assertThat(single(connection, "SELECT read_only::text FROM schedules WHERE id = ?", imported))
                    .isEqualTo("false");
        }
    }

    @Test
    void backfillSkipsRowsTheNewTablesRejectAndLetsParityShowThem() throws SQLException {
        String schema = "calendar_tables_backfill_conflict";
        migrate(schema, BEFORE);
        UUID booking;
        try (Connection connection = connect(schema)) {
            UUID owner = insertUser(connection);
            insertAccount(connection, owner, "CONNECTED");
            booking = insertSchedule(connection, owner);
            insertSyncLink(connection, owner, booking, "/cal/a.ics", "v1");
            insertSyncLink(connection, owner, booking, "/cal/b.ics", "v1");
            UUID stray = insertSchedule(connection, owner);
            pair(connection, stray, "unknown_calendar", "X-1", false);
            insertSyncState(connection, owner, 1, null);
            execute(
                    connection,
                    "UPDATE calendar_sync_states SET provider_key = 'unknown_calendar' WHERE user_id = ?",
                    owner);
        }

        migrate(schema, MigrationVersion.LATEST);

        try (Connection connection = connect(schema)) {
            assertThat(single(
                            connection,
                            "SELECT count(*)::text FROM calendar_event_links WHERE schedule_id = ?",
                            booking))
                    .isEqualTo("1");
            assertThat(parityMismatches(connection))
                    .extracting(line -> line.substring(0, line.lastIndexOf(' ')))
                    .containsExactlyInAnyOrder(
                            "server link missing", "device pair missing link", "sync state mismatch");
        }
    }

    @Test
    void mirrorsEveryWayTheDevicePairChanges() throws SQLException {
        try (Connection connection = connect(TRIGGERS)) {
            UUID owner = insertUser(connection);
            UUID schedule = insertSchedule(connection, owner);

            pair(connection, schedule, APPLE, "EK-1", true);
            assertThat(originOf(connection, schedule)).isEqualTo("IMPORTED");
            assertThat(parityMismatches(connection)).isEmpty();

            pair(connection, schedule, APPLE, "EK-1", true);
            pair(connection, schedule, APPLE, "EK-2", false);
            assertThat(single(
                            connection,
                            "SELECT external_event_id FROM calendar_event_links WHERE schedule_id = ?",
                            schedule))
                    .isEqualTo("EK-2");
            assertThat(parityMismatches(connection)).isEmpty();

            pair(connection, schedule, null, null, false);
            assertThat(linksOf(connection, schedule)).isZero();
            assertThat(parityMismatches(connection)).isEmpty();

            pair(connection, schedule, APPLE, "EK-3", false);
            UUID heir = insertUser(connection);
            execute(
                    connection,
                    """
                    UPDATE schedules SET user_id = ?, external_calendar_provider = NULL, external_calendar_event_id = NULL,
                           external_calendar_imported = FALSE
                     WHERE id = ?
                    """,
                    heir,
                    schedule);
            assertThat(linksOf(connection, schedule)).isZero();

            pair(connection, schedule, APPLE, "EK-4", false);
            execute(connection, "DELETE FROM schedules WHERE id = ?", schedule);
            assertThat(parityMismatches(connection)).isEmpty();
        }
    }

    @Test
    void createsTheDeviceConnectionWhicheverRowComesFirst() throws SQLException {
        try (Connection connection = connect(TRIGGERS)) {
            UUID owner = insertUser(connection);

            insertSyncState(connection, owner, 1, null);
            insertIdentity(connection, owner, "secret");
            execute(
                    connection,
                    "UPDATE calendar_sync_states SET generation = 2, disconnected_at = now() WHERE user_id = ?",
                    owner);
            UUID schedule = insertSchedule(connection, owner);
            pair(connection, schedule, APPLE, "EK-1", false);

            assertThat(single(connection, "SELECT count(*)::text FROM calendar_connections WHERE user_id = ?", owner))
                    .isEqualTo("1");
            assertThat(single(connection, "SELECT generation::text FROM calendar_connections WHERE user_id = ?", owner))
                    .isEqualTo("2");
            assertThat(parityMismatches(connection)).isEmpty();
        }
    }

    @Test
    void mirrorsTheNaverAccountLinksAndSkippedBookings() throws SQLException {
        try (Connection connection = connect(TRIGGERS)) {
            UUID owner = insertUser(connection);
            UUID account = insertAccount(connection, owner, "CONNECTED");
            insertSkipped(connection, account, "/cal/a.ics", "v1");
            assertThat(parityMismatches(connection)).isEmpty();

            UUID booking = insertSchedule(connection, owner);
            setSource(connection, booking, "IMPORTED");
            execute(connection, "DELETE FROM calendar_import_skipped_events WHERE account_id = ?", account);
            UUID link = insertSyncLink(connection, owner, booking, "/cal/a.ics", "v2");
            execute(connection, "UPDATE calendar_sync_links SET remote_version = 'v3' WHERE id = ?", link);
            execute(
                    connection,
                    """
                    UPDATE calendar_import_accounts
                       SET status = 'NEEDS_RECONNECT', last_synced_at = now(), sync_claimed_until = now(),
                           other_calendar_event_count = 4, calendar_url = '/cal2/', calendar_name = '예약 2'
                     WHERE id = ?
                    """,
                    account);
            assertThat(parityMismatches(connection)).isEmpty();

            execute(connection, "DELETE FROM calendar_import_accounts WHERE id = ?", account);
            execute(connection, "DELETE FROM schedules WHERE id = ?", booking);
            assertThat(single(connection, "SELECT count(*)::text FROM calendar_connections WHERE id = ?", account))
                    .isEqualTo("0");
            assertThat(parityMismatches(connection)).isEmpty();
        }
    }

    @Test
    void keepsTheDisconnectGenerationOnTheServerConnectionToo() throws SQLException {
        try (Connection connection = connect(TRIGGERS)) {
            UUID owner = insertUser(connection);
            UUID account = insertAccount(connection, owner, "CONNECTED");

            execute(
                    connection,
                    "INSERT INTO calendar_sync_states (user_id, provider_key, generation, disconnected_at) VALUES (?, ?, 1, now())",
                    owner,
                    NAVER);

            assertThat(single(connection, "SELECT generation::text FROM calendar_connections WHERE id = ?", account))
                    .isEqualTo("1");
            assertThat(parityMismatches(connection)).isEmpty();

            execute(connection, "UPDATE calendar_connections SET generation = 2 WHERE id = ?", account);
            assertThat(single(
                            connection,
                            "SELECT generation::text FROM calendar_sync_states WHERE user_id = ? AND provider_key = 'naver_calendar'",
                            owner))
                    .isEqualTo("2");
            assertThat(parityMismatches(connection)).isEmpty();
        }
    }

    @Test
    void followsWithdrawalWhichDeletesTheSecretAndLinks() throws SQLException {
        try (Connection connection = connect(TRIGGERS)) {
            UUID owner = insertUser(connection);
            insertIdentity(connection, owner, "secret");
            insertSyncState(connection, owner, 2, OffsetDateTime.parse("2026-10-20T00:00:00Z"));
            UUID account = insertAccount(connection, owner, "CONNECTED");
            UUID booking = insertSchedule(connection, owner);
            insertSyncLink(connection, owner, booking, "/cal/a.ics", "v1");

            execute(connection, "DELETE FROM calendar_sync_links WHERE user_id = ?", owner);
            execute(connection, "DELETE FROM calendar_sync_identities WHERE user_id = ?", owner);
            execute(connection, "DELETE FROM calendar_import_accounts WHERE id = ?", account);
            execute(connection, "DELETE FROM calendar_sync_states WHERE user_id = ?", owner);

            assertThat(single(connection, "SELECT mark_secret FROM calendar_connections WHERE user_id = ?", owner))
                    .isNull();
            assertThat(single(connection, "SELECT generation::text FROM calendar_connections WHERE user_id = ?", owner))
                    .isEqualTo("0");
            assertThat(parityMismatches(connection)).isEmpty();
        }
    }

    @Test
    void readOnlyFollowsTheSourceOnEveryWrite() throws SQLException {
        try (Connection connection = connect(TRIGGERS)) {
            UUID schedule = insertSchedule(connection, insertUser(connection));

            setSource(connection, schedule, "IMPORTED");
            assertThat(single(connection, "SELECT read_only::text FROM schedules WHERE id = ?", schedule))
                    .isEqualTo("true");
            setSource(connection, schedule, "MANUAL");
            assertThat(single(connection, "SELECT read_only::text FROM schedules WHERE id = ?", schedule))
                    .isEqualTo("false");
        }
    }

    @Test
    void neverFailsTheLegacyWriteAndRecordsWhatItCouldNotMirror() throws SQLException {
        try (Connection connection = connect(TRIGGERS)) {
            UUID owner = insertUser(connection);
            UUID schedule = insertSchedule(connection, owner);
            UUID account = insertAccount(connection, owner, "CONNECTED");
            UUID booking = insertSchedule(connection, owner);

            pair(connection, schedule, "unknown_calendar", "X-1", false);
            insertSyncLink(connection, owner, booking, "/cal/a.ics", "v1");
            insertSyncLink(connection, owner, booking, "/cal/b.ics", "v1");

            assertThat(single(connection, "SELECT external_calendar_provider FROM schedules WHERE id = ?", schedule))
                    .isEqualTo("unknown_calendar");
            assertThat(single(
                            connection,
                            "SELECT count(*)::text FROM calendar_sync_links WHERE schedule_id = ?",
                            booking))
                    .isEqualTo("2");
            List<String> drift = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT source FROM calendar_migration_drift WHERE row_key IN (?, ?) ORDER BY id")) {
                statement.setString(1, schedule.toString());
                statement.setString(2, account.toString());
                try (ResultSet rows = statement.executeQuery()) {
                    while (rows.next()) {
                        drift.add(rows.getString(1));
                    }
                }
            }
            assertThat(drift).containsExactly("schedules.pair");
            assertThat(single(
                            connection,
                            "SELECT count(*)::text FROM calendar_migration_drift WHERE source = 'calendar_sync_links'"
                                    + " AND row_key IN (SELECT id::text FROM calendar_sync_links WHERE schedule_id = ?)",
                            booking))
                    .isEqualTo("1");
            execute(connection, "DELETE FROM calendar_migration_drift");
            execute(connection, "DELETE FROM schedules WHERE id IN (?, ?)", schedule, booking);
            execute(connection, "DELETE FROM calendar_import_accounts WHERE id = ?", account);
        }
    }

    @Test
    void writingTheDeviceConnectionAndLinksKeepsTheOldColumnsRight() throws SQLException {
        try (Connection connection = connect(TRIGGERS)) {
            UUID owner = insertUser(connection);
            UUID device = UUID.randomUUID();
            execute(
                    connection,
                    """
                    INSERT INTO calendar_connections (id, user_id, provider_key, reader, direction, connected_at)
                    VALUES (?, ?, 'apple_local', 'DEVICE', 'TWO_WAY', now())
                    """,
                    device,
                    owner);
            execute(connection, "UPDATE calendar_connections SET mark_secret = 's1' WHERE id = ?", device);
            execute(
                    connection,
                    "UPDATE calendar_connections SET generation = generation + 1, disconnected_at = now() WHERE id = ?",
                    device);
            assertThat(single(connection, "SELECT secret FROM calendar_sync_identities WHERE user_id = ?", owner))
                    .isEqualTo("s1");
            assertThat(single(connection, "SELECT generation::text FROM calendar_sync_states WHERE user_id = ?", owner))
                    .isEqualTo("1");

            UUID schedule = insertSchedule(connection, owner);
            UUID link = insertEventLink(connection, device, schedule, "EK-1", "IMPORTED", "LINKED");
            assertThat(single(connection, "SELECT external_calendar_event_id FROM schedules WHERE id = ?", schedule))
                    .isEqualTo("EK-1");
            assertThat(parityMismatches(connection)).isEmpty();

            execute(connection, "UPDATE calendar_event_links SET external_event_id = 'EK-2' WHERE id = ?", link);
            assertThat(single(connection, "SELECT external_calendar_event_id FROM schedules WHERE id = ?", schedule))
                    .isEqualTo("EK-2");
            execute(connection, "UPDATE calendar_event_links SET origin = 'EXPORTED' WHERE id = ?", link);
            assertThat(single(
                            connection,
                            "SELECT external_calendar_imported::text FROM schedules WHERE id = ?",
                            schedule))
                    .isEqualTo("false");
            assertThat(parityMismatches(connection)).isEmpty();

            execute(connection, "DELETE FROM calendar_event_links WHERE id = ?", link);
            assertThat(single(connection, "SELECT external_calendar_event_id FROM schedules WHERE id = ?", schedule))
                    .isNull();
            execute(connection, "UPDATE calendar_connections SET mark_secret = NULL WHERE id = ?", device);
            assertThat(single(
                            connection, "SELECT count(*)::text FROM calendar_sync_identities WHERE user_id = ?", owner))
                    .isEqualTo("0");
            assertThat(parityMismatches(connection)).isEmpty();
        }
    }

    @Test
    void writingTheServerConnectionAndLinksKeepsTheOldTablesRight() throws SQLException {
        try (Connection connection = connect(TRIGGERS)) {
            UUID owner = insertUser(connection);
            UUID server = UUID.randomUUID();
            try (PreparedStatement statement = connection.prepareStatement(
                    """
                    INSERT INTO calendar_connections (id, user_id, provider_key, reader, direction, status, account_label,
                                                      credential_kind, credential_enc, connected_at)
                    VALUES (?, ?, 'naver_calendar', 'SERVER', 'IMPORT_ONLY', 'CONNECTED', 'minji', 'APP_PASSWORD', ?, now())
                    """)) {
                statement.setObject(1, server);
                statement.setObject(2, owner);
                statement.setBytes(3, new byte[] {1, 1, 4, 4});
                statement.executeUpdate();
            }
            assertThat(single(connection, "SELECT count(*)::text FROM calendar_import_accounts WHERE id = ?", server))
                    .isEqualTo("0");
            execute(
                    connection,
                    "INSERT INTO calendar_connection_calendars (connection_id, external_calendar_id, name) VALUES (?, '/cal/', '예약')",
                    server);
            assertThat(single(connection, "SELECT calendar_url FROM calendar_import_accounts WHERE id = ?", server))
                    .isEqualTo("/cal/");

            UUID skipped = insertEventLink(connection, server, null, "/cal/a.ics", "IMPORTED", "SKIPPED");
            assertThat(parityMismatches(connection)).isEmpty();
            UUID booking = insertSchedule(connection, owner);
            setSource(connection, booking, "IMPORTED");
            execute(
                    connection,
                    "UPDATE calendar_event_links SET state = 'LINKED', schedule_id = ? WHERE id = ?",
                    booking,
                    skipped);
            assertThat(single(connection, "SELECT schedule_id::text FROM calendar_sync_links WHERE id = ?", skipped))
                    .isEqualTo(booking.toString());
            assertThat(single(
                            connection,
                            "SELECT count(*)::text FROM calendar_import_skipped_events WHERE account_id = ?",
                            server))
                    .isEqualTo("0");
            execute(
                    connection,
                    "UPDATE calendar_connections SET status = 'NEEDS_RECONNECT', last_synced_at = now() WHERE id = ?",
                    server);
            assertThat(parityMismatches(connection)).isEmpty();

            execute(connection, "DELETE FROM calendar_connections WHERE id = ?", server);
            assertThat(single(connection, "SELECT count(*)::text FROM calendar_import_accounts WHERE id = ?", server))
                    .isEqualTo("0");
            assertThat(single(connection, "SELECT count(*)::text FROM calendar_sync_links WHERE user_id = ?", owner))
                    .isEqualTo("0");
            execute(connection, "DELETE FROM schedules WHERE id = ?", booking);
            assertThat(parityMismatches(connection)).isEmpty();
        }
    }

    private static UUID insertEventLink(
            Connection connection, UUID connectionId, UUID scheduleId, String eventId, String origin, String state)
            throws SQLException {
        UUID linkId = UUID.randomUUID();
        execute(
                connection,
                """
                INSERT INTO calendar_event_links (id, connection_id, schedule_id, external_event_id, origin, state,
                                                  remote_version, last_synced_at)
                VALUES (?, ?, ?, ?, ?, ?, 'v1', now())
                """,
                linkId,
                connectionId,
                scheduleId,
                eventId,
                origin,
                state);
        return linkId;
    }

    private static List<String> parityMismatches(Connection connection) throws SQLException {
        List<String> mismatches = new ArrayList<>();
        try (Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery(parityQuery())) {
            while (rows.next()) {
                mismatches.add(rows.getString(1) + " " + rows.getString(2));
            }
        }
        return mismatches;
    }

    private static String parityQuery() {
        try (InputStream in =
                CalendarConnectionsMigrationTest.class.getResourceAsStream("/calendar-tables/parity.sql")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException | NullPointerException missing) {
            throw new IllegalStateException("calendar-tables/parity.sql is missing", missing);
        }
    }

    private static void migrate(String schema, MigrationVersion target) {
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .schemas(schema, "public")
                .locations(MigrationLocations.all())
                .target(target)
                .load()
                .migrate();
    }

    private static Connection connect(String schema) throws SQLException {
        Connection connection =
                DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        try (Statement statement = connection.createStatement()) {
            statement.execute("SET search_path TO " + schema + ", public");
        }
        return connection;
    }

    private static UUID insertUser(Connection connection) throws SQLException {
        UUID userId = UUID.randomUUID();
        execute(
                connection,
                "INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')",
                userId,
                "민지-" + userId);
        return userId;
    }

    private static UUID insertSchedule(Connection connection, UUID userId) throws SQLException {
        UUID scheduleId = UUID.randomUUID();
        try (PreparedStatement statement = connection.prepareStatement(
                """
                INSERT INTO schedules (id, user_id, title_enc, start_at, timezone, status, recurrence_rule)
                VALUES (?, ?, ?, ?, 'Asia/Seoul', 'ACTIVE', 'NONE')
                """)) {
            statement.setObject(1, scheduleId);
            statement.setObject(2, userId);
            statement.setBytes(3, new byte[] {1, 1, 2, 3});
            statement.setObject(4, OffsetDateTime.parse("2026-10-10T01:00:00Z"));
            statement.executeUpdate();
        }
        return scheduleId;
    }

    private static void pair(Connection connection, UUID scheduleId, String provider, String eventId, boolean imported)
            throws SQLException {
        execute(
                connection,
                """
                UPDATE schedules SET external_calendar_provider = ?, external_calendar_event_id = ?,
                       external_calendar_imported = ?
                 WHERE id = ?
                """,
                provider,
                eventId,
                imported,
                scheduleId);
    }

    private static void setSource(Connection connection, UUID scheduleId, String source) throws SQLException {
        execute(connection, "UPDATE schedules SET source = ? WHERE id = ?", source, scheduleId);
    }

    private static void insertSyncState(
            Connection connection, UUID userId, long generation, OffsetDateTime disconnectedAt) throws SQLException {
        execute(
                connection,
                "INSERT INTO calendar_sync_states (user_id, provider_key, generation, disconnected_at) VALUES (?, ?, ?, ?)",
                userId,
                APPLE,
                generation,
                disconnectedAt);
    }

    private static void insertIdentity(Connection connection, UUID userId, String secret) throws SQLException {
        execute(connection, "INSERT INTO calendar_sync_identities (user_id, secret) VALUES (?, ?)", userId, secret);
    }

    private static UUID insertAccount(Connection connection, UUID userId, String status) throws SQLException {
        UUID accountId = UUID.randomUUID();
        try (PreparedStatement statement = connection.prepareStatement(
                """
                INSERT INTO calendar_import_accounts (id, user_id, provider_key, username, password_enc,
                                                      calendar_url, calendar_name, status, connected_at)
                VALUES (?, ?, ?, 'minji', ?, '/cal/', '예약', ?, now())
                """)) {
            statement.setObject(1, accountId);
            statement.setObject(2, userId);
            statement.setString(3, NAVER);
            statement.setBytes(4, new byte[] {1, 1, 9, 8, 7});
            statement.setString(5, status);
            statement.executeUpdate();
        }
        return accountId;
    }

    private static UUID insertSyncLink(
            Connection connection, UUID userId, UUID scheduleId, String eventId, String remoteVersion)
            throws SQLException {
        UUID linkId = UUID.randomUUID();
        execute(
                connection,
                """
                INSERT INTO calendar_sync_links (id, user_id, provider_key, external_calendar_id, external_event_id,
                                                 schedule_id, remote_version, last_synced_at)
                VALUES (?, ?, ?, '/cal/', ?, ?, ?, now())
                """,
                linkId,
                userId,
                NAVER,
                eventId,
                scheduleId,
                remoteVersion);
        return linkId;
    }

    private static void insertSkipped(Connection connection, UUID accountId, String eventId, String remoteVersion)
            throws SQLException {
        execute(
                connection,
                "INSERT INTO calendar_import_skipped_events (account_id, external_event_id, remote_version) VALUES (?, ?, ?)",
                accountId,
                eventId,
                remoteVersion);
    }

    private static String originOf(Connection connection, UUID scheduleId) throws SQLException {
        return single(connection, "SELECT origin FROM calendar_event_links WHERE schedule_id = ?", scheduleId);
    }

    private static long linksOf(Connection connection, UUID scheduleId) throws SQLException {
        return Long.parseLong(single(
                connection, "SELECT count(*)::text FROM calendar_event_links WHERE schedule_id = ?", scheduleId));
    }

    private static String single(Connection connection, String sql, Object parameter) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, parameter);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? rows.getString(1) : null;
            }
        }
    }

    private static void execute(Connection connection, String sql, Object... parameters) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < parameters.length; i++) {
                statement.setObject(i + 1, parameters[i]);
            }
            statement.executeUpdate();
        }
    }
}
