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
import java.util.LinkedHashMap;
import java.util.Map;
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
 * 캘린더 연동 표 재설계 배포 B(V20261029_1130). 옛 표·새 표가 함께 있던 모양(A2)에 행을 넣고 마이그레이션을 올린 뒤, 출처 값이
 * 규칙대로 정리되고(IMPORTED → CALENDAR, 아이폰에서 가져온 MANUAL → CALENDAR, 네이버의 출처 칸 비움) 옛 표·옛 칸·트리거가 남지
 * 않았는지 본다. 판정은 운영 사본 점검과 같은 파일({@code calendar-tables/deploy-b-before.sql}·{@code deploy-b-after.sql})로 한다 —
 * {@code same} 줄은 앞뒤가 같고 {@code zero} 줄은 0이다.
 */
@Testcontainers
class CalendarTablesDropLegacyMigrationTest {

    private static final MigrationVersion BEFORE = MigrationVersion.fromVersion("20261029.0900");
    private static final String SCHEMA = "calendar_tables_drop_legacy";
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
    }

    @Test
    void settlesSourcesAndDropsEveryLegacyTableColumnAndTrigger() throws SQLException {
        migrate(BEFORE);
        UUID appleImported;
        UUID appleExported;
        UUID appleImportedDeleted;
        UUID handMade;
        UUID fromMessenger;
        UUID booking;
        UUID bookingWithoutLink;
        UUID connection;
        Map<String, Long> before;
        try (Connection db = connect()) {
            UUID minji = insertUser(db);
            appleImported = insertSchedule(db, minji);
            pair(db, appleImported, "EK-1", true);
            appleExported = insertSchedule(db, minji);
            pair(db, appleExported, "EK-2", false);
            appleImportedDeleted = insertSchedule(db, minji);
            pair(db, appleImportedDeleted, "EK-3", true);
            execute(
                    db,
                    "UPDATE schedules SET deleted_at = now(), deleted_via = 'SYNC' WHERE id = ?",
                    appleImportedDeleted);
            handMade = insertSchedule(db, minji);
            fromMessenger = insertSchedule(db, minji);
            execute(
                    db,
                    """
                    UPDATE schedules SET source = 'AI', source_platform = 'kakao', source_room_id = 'room-1',
                           source_channel_name = '가족', source_external_message_id = 'msg-1'
                     WHERE id = ?
                    """,
                    fromMessenger);
            insertIdentity(db, minji, "secret-minji");

            UUID seojun = insertUser(db);
            connection = insertAccount(db, seojun);
            booking = insertImported(db, seojun, "/cal/b1.ics");
            insertSyncLink(db, seojun, booking, "/cal/b1.ics");
            bookingWithoutLink = insertImported(db, seojun, "/cal/b2.ics");
            insertSkipped(db, connection, "/cal/b3.ics");

            before = checks(db, "deploy-b-before.sql");
        }

        // 배포 B까지만 올린다 — 대조 조회문(deploy-b-after.sql)이 그때의 칸(source·read_only)을 읽는다. 그 칸은 재설계 PR-E가 곁 줄로 옮겼다.
        migrate(MigrationVersion.fromVersion("20261029.1130"));

        try (Connection db = connect()) {
            Map<String, Long> after = checks(db, "deploy-b-after.sql");
            before.forEach((name, value) -> {
                if (name.startsWith("zero ")) {
                    assertThat(value).as(name + " before").isZero();
                }
            });
            after.forEach((name, value) -> {
                if (name.startsWith("zero ")) {
                    assertThat(value).as(name + " after").isZero();
                } else {
                    assertThat(value).as(name).isEqualTo(before.get(name));
                }
            });

            assertThat(sourceOf(db, appleImported)).isEqualTo("CALENDAR/false");
            assertThat(sourceOf(db, appleImportedDeleted)).isEqualTo("CALENDAR/false");
            assertThat(sourceOf(db, appleExported)).isEqualTo("MANUAL/false");
            assertThat(sourceOf(db, handMade)).isEqualTo("MANUAL/false");
            assertThat(sourceOf(db, fromMessenger)).isEqualTo("AI/false");
            assertThat(sourceOf(db, booking)).isEqualTo("CALENDAR/true");
            assertThat(sourceOf(db, bookingWithoutLink)).isEqualTo("CALENDAR/true");

            assertThat(single(
                            db,
                            "SELECT concat_ws('|', source_platform, source_room_id, source_channel_name,"
                                    + " source_external_message_id) FROM schedules WHERE id = ?",
                            booking))
                    .isEmpty();
            assertThat(single(
                            db,
                            "SELECT concat_ws('|', source_platform, source_room_id, source_channel_name,"
                                    + " source_external_message_id) FROM schedules WHERE id = ?",
                            fromMessenger))
                    .isEqualTo("kakao|room-1|가족|msg-1");
            // 출처 칸에만 원본이 있던 네이버 일정은 지우기 전에 이음으로 옮겨졌다.
            assertThat(single(
                            db,
                            "SELECT external_event_id || '/' || origin || '/' || state FROM calendar_event_links"
                                    + " WHERE schedule_id = ?",
                            bookingWithoutLink))
                    .isEqualTo("/cal/b2.ics/IMPORTED/LINKED");
            assertThat(single(
                            db,
                            "SELECT mark_secret FROM calendar_connections WHERE provider_key = ? AND mark_secret IS NOT NULL",
                            APPLE))
                    .isEqualTo("secret-minji");
        }
    }

    private static Map<String, Long> checks(Connection db, String file) throws SQLException {
        Map<String, Long> values = new LinkedHashMap<>();
        try (Statement statement = db.createStatement();
                ResultSet rows = statement.executeQuery(resource(file))) {
            while (rows.next()) {
                String kind = rows.getString("kind");
                if (!"info".equals(kind)) {
                    values.put(kind + " " + rows.getString("check_name"), rows.getLong("value"));
                }
            }
        }
        return values;
    }

    private static String resource(String file) {
        try (InputStream in =
                CalendarTablesDropLegacyMigrationTest.class.getResourceAsStream("/calendar-tables/" + file)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException | NullPointerException missing) {
            throw new IllegalStateException("calendar-tables/" + file + " is missing", missing);
        }
    }

    private static void migrate(MigrationVersion target) {
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .schemas(SCHEMA, "public")
                .locations(MigrationLocations.all())
                .target(target)
                .load()
                .migrate();
    }

    private static Connection connect() throws SQLException {
        Connection connection =
                DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        try (Statement statement = connection.createStatement()) {
            statement.execute("SET search_path TO " + SCHEMA + ", public");
        }
        return connection;
    }

    private static UUID insertUser(Connection db) throws SQLException {
        UUID userId = UUID.randomUUID();
        execute(db, "INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", userId, "민지-" + userId);
        return userId;
    }

    private static UUID insertSchedule(Connection db, UUID userId) throws SQLException {
        UUID scheduleId = UUID.randomUUID();
        try (PreparedStatement statement = db.prepareStatement(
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

    /** 옛 짝 칸에 쓴다 — 그때의 트리거가 기기 연결과 이음을 만든다. */
    private static void pair(Connection db, UUID scheduleId, String eventId, boolean imported) throws SQLException {
        execute(
                db,
                """
                UPDATE schedules SET external_calendar_provider = ?, external_calendar_event_id = ?,
                       external_calendar_imported = ?
                 WHERE id = ?
                """,
                APPLE,
                eventId,
                imported,
                scheduleId);
    }

    /** 그때 서버가 적던 모양의 네이버 일정 — 출처 IMPORTED, 출처 칸에 캘린더 주소·이름·예약 id. */
    private static UUID insertImported(Connection db, UUID userId, String eventId) throws SQLException {
        UUID scheduleId = insertSchedule(db, userId);
        execute(
                db,
                """
                UPDATE schedules SET source = 'IMPORTED', source_platform = ?, source_room_id = '/cal/',
                       source_channel_name = '예약', source_external_message_id = ?
                 WHERE id = ?
                """,
                NAVER,
                eventId,
                scheduleId);
        return scheduleId;
    }

    private static void insertIdentity(Connection db, UUID userId, String secret) throws SQLException {
        execute(db, "INSERT INTO calendar_sync_identities (user_id, secret) VALUES (?, ?)", userId, secret);
    }

    private static UUID insertAccount(Connection db, UUID userId) throws SQLException {
        UUID accountId = UUID.randomUUID();
        try (PreparedStatement statement = db.prepareStatement(
                """
                INSERT INTO calendar_import_accounts (id, user_id, provider_key, username, password_enc,
                                                      calendar_url, calendar_name, status, connected_at)
                VALUES (?, ?, ?, 'seojun', ?, '/cal/', '예약', 'CONNECTED', now())
                """)) {
            statement.setObject(1, accountId);
            statement.setObject(2, userId);
            statement.setString(3, NAVER);
            statement.setBytes(4, new byte[] {1, 1, 9, 8, 7});
            statement.executeUpdate();
        }
        return accountId;
    }

    private static void insertSyncLink(Connection db, UUID userId, UUID scheduleId, String eventId)
            throws SQLException {
        execute(
                db,
                """
                INSERT INTO calendar_sync_links (id, user_id, provider_key, external_calendar_id, external_event_id,
                                                 schedule_id, remote_version, last_synced_at)
                VALUES (?, ?, ?, '/cal/', ?, ?, 'v1', now())
                """,
                UUID.randomUUID(),
                userId,
                NAVER,
                eventId,
                scheduleId);
    }

    private static void insertSkipped(Connection db, UUID accountId, String eventId) throws SQLException {
        execute(
                db,
                "INSERT INTO calendar_import_skipped_events (account_id, external_event_id, remote_version) VALUES (?, ?, 'v9')",
                accountId,
                eventId);
    }

    private static String sourceOf(Connection db, UUID scheduleId) throws SQLException {
        return single(db, "SELECT source || '/' || read_only FROM schedules WHERE id = ?", scheduleId);
    }

    private static String single(Connection db, String sql, Object parameter) throws SQLException {
        try (PreparedStatement statement = db.prepareStatement(sql)) {
            statement.setObject(1, parameter);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? rows.getString(1) : null;
            }
        }
    }

    private static void execute(Connection db, String sql, Object... parameters) throws SQLException {
        try (PreparedStatement statement = db.prepareStatement(sql)) {
            for (int i = 0; i < parameters.length; i++) {
                statement.setObject(i + 1, parameters[i]);
            }
            statement.executeUpdate();
        }
    }
}
