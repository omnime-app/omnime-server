package com.jaeychoi.omnime.infrastructure.persistence.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.infrastructure.persistence.BlankPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;

/**
 * {@code marketing_enabled}를 지우는 마이그레이션은 boolean만 켜져 있던 행의 유일한 진실을 함께 버릴 수
 * 있다. 지우기 전에 두 컬럼을 맞추는지 실제 Postgres에 걸어 확인한다.
 */
@Testcontainers
class NotificationSettingsSchemaTest {

    /** "연동 일정" 갈래 칸을 지우기(V20261005_1846) 직전 — 갈래를 나눈 마이그레이션이 그 칸을 켠 채 붙였는지 거기서 본다. */
    private static final MigrationVersion BEFORE_CONNECTED_SOURCE_DROPPED =
            MigrationVersion.fromVersion("20261005.1845");

    private static final OffsetDateTime SETTINGS_WRITTEN_AT = OffsetDateTime.parse("2026-01-01T00:00:00Z");
    private static final OffsetDateTime ALREADY_AGREED_AT = OffsetDateTime.parse("2026-03-03T00:00:00Z");
    private static final OffsetDateTime WITHDRAWN_AGREED_AT = OffsetDateTime.parse("2026-02-02T00:00:00Z");

    private static final List<String> CATEGORY_COLUMNS = List.of(
            "connected_source_enabled", "requested_analysis_enabled", "event_reminder_enabled", "held_request_enabled");

    @Container
    private static final BlankPostgres POSTGRES = new BlankPostgres();

    @Test
    void reconcilesTheTwoMarketingColumnsBeforeDroppingTheBoolean() throws SQLException {
        String schema = "marketing_timestamp_only";
        migrate(schema, MigrationVersion.fromVersion("18"));

        UUID stampedFromBoolean;
        UUID withdrawn;
        UUID alreadyAgreed;
        UUID neverAgreed;
        try (Connection connection = connect(schema)) {
            stampedFromBoolean = insertSettings(connection, true, null);
            withdrawn = insertSettings(connection, false, WITHDRAWN_AGREED_AT);
            alreadyAgreed = insertSettings(connection, true, ALREADY_AGREED_AT);
            neverAgreed = insertSettings(connection, false, null);
        }

        migrate(schema, MigrationVersion.LATEST);

        try (Connection connection = connect(schema)) {
            assertThat(marketingAgreedAtOf(connection, stampedFromBoolean))
                    .as("boolean만 켜져 있던 행의 동의 사실을 버리지 않는다")
                    .isEqualTo(SETTINGS_WRITTEN_AT);
            assertThat(marketingAgreedAtOf(connection, withdrawn))
                    .as("철회한 행에 시각이 남아 있으면 수신 동의로 되살아난다")
                    .isNull();
            assertThat(marketingAgreedAtOf(connection, alreadyAgreed)).isEqualTo(ALREADY_AGREED_AT);
            assertThat(marketingAgreedAtOf(connection, neverAgreed)).isNull();
            assertThat(hasColumn(connection, schema, "marketing_enabled")).isFalse();
        }
    }

    /**
     * 갈래를 나누는 마이그레이션은 새 컬럼을 켠 채로 붙여야 한다. 기본값을 FALSE로 두면 이 배포가
     * <b>지금 켜져 있는 알림을 조용히 끄는</b> 셈이 되고, 사용자는 알림이 끊긴 것을 며칠 뒤에야 안다.
     * 반대로 푸시를 꺼 둔 사람에게는 마스터가 그대로 남아야 한다.
     */
    @Test
    void leavesEveryCategoryOnForRowsThatAlreadyHadPushEnabled() throws SQLException {
        String schema = "notification_categories";
        migrate(schema, MigrationVersion.fromVersion("20260903.1716"));

        UUID receiving;
        UUID silenced;
        try (Connection connection = connect(schema)) {
            receiving = insertCategorylessSettings(connection, true);
            silenced = insertCategorylessSettings(connection, false);
        }

        migrate(schema, BEFORE_CONNECTED_SOURCE_DROPPED);

        try (Connection connection = connect(schema)) {
            for (String column : CATEGORY_COLUMNS) {
                assertThat(flagOf(connection, receiving, column))
                        .as("%s가 꺼진 채로 붙으면 받고 있던 알림이 멈춘다", column)
                        .isTrue();
                assertThat(flagOf(connection, silenced, column))
                        .as("갈래는 켜져 있어도 마스터가 꺼져 있으면 아무것도 나가지 않는다")
                        .isTrue();
            }
            assertThat(flagOf(connection, silenced, "push_enabled")).isFalse();
        }
    }

    /** 모임 갈래도 켠 채로 붙는다. 꺼진 채로 붙으면 모임 알림이 처음부터 아무에게도 가지 않는다. */
    @Test
    void addsTheTeamCategorySwitchedOnForExistingRows() throws SQLException {
        String schema = "team_notifications";
        migrate(schema, MigrationVersion.fromVersion("20261004.0004"));

        UUID existing;
        try (Connection connection = connect(schema)) {
            existing = insertCategorylessSettings(connection, true);
        }

        migrate(schema, MigrationVersion.LATEST);

        try (Connection connection = connect(schema)) {
            assertThat(flagOf(connection, existing, "team_enabled")).isTrue();
        }
    }

    /** "근무 종료 후 연장 여부 묻기"도 켠 채로 붙는다(기획 Q1 기본 켬). */
    @Test
    void addsTheShiftOvertimeAskSwitchedOnForExistingRows() throws SQLException {
        String schema = "shift_overtime_ask_notifications";
        migrate(schema, MigrationVersion.fromVersion("20261031.2049"));

        UUID existing;
        try (Connection connection = connect(schema)) {
            existing = insertCategorylessSettings(connection, true);
        }

        migrate(schema, MigrationVersion.LATEST);

        try (Connection connection = connect(schema)) {
            assertThat(flagOf(connection, existing, "shift_overtime_ask_enabled"))
                    .isTrue();
        }
    }

    private static UUID insertCategorylessSettings(Connection connection, boolean pushEnabled) throws SQLException {
        UUID userId = UUID.randomUUID();
        try (PreparedStatement statement =
                connection.prepareStatement("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, ?)")) {
            statement.setObject(1, userId);
            statement.setString(2, "재영-" + userId);
            statement.setString(3, "Asia/Seoul");
            statement.executeUpdate();
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO notification_settings (user_id, push_enabled, updated_at) VALUES (?, ?, ?)")) {
            statement.setObject(1, userId);
            statement.setBoolean(2, pushEnabled);
            statement.setObject(3, SETTINGS_WRITTEN_AT);
            statement.executeUpdate();
        }
        return userId;
    }

    private static boolean flagOf(Connection connection, UUID userId, String column) throws SQLException {
        try (PreparedStatement statement =
                connection.prepareStatement("SELECT " + column + " FROM notification_settings WHERE user_id = ?")) {
            statement.setObject(1, userId);
            try (ResultSet rows = statement.executeQuery()) {
                rows.next();
                return rows.getBoolean(1);
            }
        }
    }

    private static void migrate(String schema, MigrationVersion target) {
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .schemas(schema)
                .locations(MigrationLocations.all())
                .target(target)
                .load()
                .migrate();
    }

    private static Connection connect(String schema) throws SQLException {
        Connection connection =
                DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        try (Statement statement = connection.createStatement()) {
            statement.execute("SET search_path TO " + schema);
        }
        return connection;
    }

    private static UUID insertSettings(Connection connection, boolean marketingEnabled, OffsetDateTime agreedAt)
            throws SQLException {
        UUID userId = UUID.randomUUID();
        try (PreparedStatement statement =
                connection.prepareStatement("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, ?)")) {
            statement.setObject(1, userId);
            // 닉네임은 사용자 사이에서 유일하다. 한 테스트가 네 사용자를 넣으므로 id에서 이름을 만든다.
            statement.setString(2, "재영-" + userId);
            statement.setString(3, "Asia/Seoul");
            statement.executeUpdate();
        }
        try (PreparedStatement statement = connection.prepareStatement(
                """
                INSERT INTO notification_settings (user_id, push_enabled, marketing_enabled, marketing_agreed_at,
                    updated_at)
                VALUES (?, TRUE, ?, ?, ?)
                """)) {
            statement.setObject(1, userId);
            statement.setBoolean(2, marketingEnabled);
            statement.setObject(3, agreedAt);
            statement.setObject(4, SETTINGS_WRITTEN_AT);
            statement.executeUpdate();
        }
        return userId;
    }

    private static OffsetDateTime marketingAgreedAtOf(Connection connection, UUID userId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT marketing_agreed_at FROM notification_settings WHERE user_id = ?")) {
            statement.setObject(1, userId);
            try (ResultSet rows = statement.executeQuery()) {
                rows.next();
                return rows.getObject(1, OffsetDateTime.class);
            }
        }
    }

    private static boolean hasColumn(Connection connection, String schema, String column) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                """
                SELECT count(*) FROM information_schema.columns
                WHERE table_schema = ? AND table_name = 'notification_settings' AND column_name = ?
                """)) {
            statement.setString(1, schema);
            statement.setString(2, column);
            try (ResultSet rows = statement.executeQuery()) {
                rows.next();
                return rows.getInt(1) > 0;
            }
        }
    }
}
