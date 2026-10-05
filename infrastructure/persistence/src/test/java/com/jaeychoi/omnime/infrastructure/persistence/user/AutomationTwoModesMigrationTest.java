package com.jaeychoi.omnime.infrastructure.persistence.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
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
 * 자동화 모드를 둘로 줄이는 마이그레이션은 이미 저장된 행의 값을 바꾼다. 반자동이 한 칸이라도 남으면 읽을 때
 * {@code AutomationMode.valueOf}가 터져 그 사용자의 설정 조회가 죽고, 재정의를 건 사람의 확인 모드를
 * 잘못 풀면 그 사람이 고른 것이 조용히 뒤집힌다. 실제 Postgres에 걸어 확인한다.
 */
@Testcontainers
class AutomationTwoModesMigrationTest {

    /** 이 마이그레이션 바로 앞. 여기까지 올린 스키마에 옛 값을 넣고 나머지를 올린다. */
    private static final MigrationVersion BEFORE = MigrationVersion.fromVersion("20260928.2024");

    /** 연동별 재정의 표를 지우기(V20261005_1844 — 연동이 모임에 붙음) 직전. 이 마이그레이션이 그 표까지 옮겼는지 거기서 본다. */
    private static final MigrationVersion BEFORE_TEAM_INTEGRATIONS = MigrationVersion.fromVersion("20261005.1609");

    @Container
    private static final BlankPostgres POSTGRES = new BlankPostgres();

    /** 확장은 데이터베이스에 하나뿐이라 모든 스키마가 볼 수 있도록 {@code public}에 미리 만든다. */
    @BeforeAll
    static void installTheVectorExtensionWhereEverySchemaCanSeeIt() throws SQLException {
        try (Connection connection = DriverManager.getConnection(
                        POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
                Statement statement = connection.createStatement()) {
            statement.execute("CREATE EXTENSION IF NOT EXISTS vector SCHEMA public");
        }
    }

    @Test
    void movesEverySemiAutomaticToAutomaticWhereverItIsStored() throws SQLException {
        String schema = "automation_two_modes_semi";
        migrate(schema, BEFORE);

        UUID userId;
        UUID connectionId;
        try (Connection connection = connect(schema)) {
            userId = insertSettings(connection, "SEMI_AUTOMATIC");
            insertSourceOverride(connection, userId, "slack", "SEMI_AUTOMATIC");
            insertSourceOverride(connection, userId, "text", "MANUAL");
            connectionId = insertConnection(connection, userId);
            insertConnectionOverride(connection, userId, connectionId, "SEMI_AUTOMATIC");
        }

        migrate(schema, BEFORE_TEAM_INTEGRATIONS);

        try (Connection connection = connect(schema)) {
            assertThat(defaultModeOf(connection, userId)).isEqualTo("AUTOMATIC");
            assertThat(sourceModeOf(connection, userId, "slack")).isEqualTo("AUTOMATIC");
            assertThat(sourceModeOf(connection, userId, "text"))
                    .as("재정의를 건 사람의 MANUAL은 고른 값이다. 그대로 둔다")
                    .isEqualTo("MANUAL");
            assertThat(connectionModeOf(connection, userId, connectionId)).isEqualTo("AUTOMATIC");
        }
    }

    @Test
    void movesAnUntouchedManualDefaultToAutomatic() throws SQLException {
        String schema = "automation_two_modes_untouched";
        migrate(schema, BEFORE);

        UUID untouched;
        try (Connection connection = connect(schema)) {
            untouched = insertSettings(connection, "MANUAL");
        }

        migrate(schema, BEFORE_TEAM_INTEGRATIONS);

        try (Connection connection = connect(schema)) {
            assertThat(defaultModeOf(connection, untouched))
                    .as("재정의가 없는 MANUAL은 대부분 처음 조회 때 깔린 기본값이라 새 기본값을 따른다")
                    .isEqualTo("AUTOMATIC");
        }
    }

    /** 출처든 연동이든 재정의가 하나라도 있으면 설정을 손댄 사람이다. 기본 모드까지 그대로 둔다. */
    @Test
    void keepsManualForAnyoneWhoSetAnOverride() throws SQLException {
        String schema = "automation_two_modes_overridden";
        migrate(schema, BEFORE);

        UUID withSourceOverride;
        UUID withConnectionOverride;
        UUID connectionId;
        try (Connection connection = connect(schema)) {
            withSourceOverride = insertSettings(connection, "MANUAL");
            insertSourceOverride(connection, withSourceOverride, "slack", "AUTOMATIC");

            withConnectionOverride = insertSettings(connection, "MANUAL");
            connectionId = insertConnection(connection, withConnectionOverride);
            insertConnectionOverride(connection, withConnectionOverride, connectionId, "MANUAL");
        }

        migrate(schema, BEFORE_TEAM_INTEGRATIONS);

        try (Connection connection = connect(schema)) {
            assertThat(defaultModeOf(connection, withSourceOverride)).isEqualTo("MANUAL");
            assertThat(sourceModeOf(connection, withSourceOverride, "slack")).isEqualTo("AUTOMATIC");
            assertThat(defaultModeOf(connection, withConnectionOverride)).isEqualTo("MANUAL");
            assertThat(connectionModeOf(connection, withConnectionOverride, connectionId))
                    .isEqualTo("MANUAL");
        }
    }

    /** {@code public}을 함께 넘겨 검색 경로에 남긴다. {@code vector} 타입이 거기에만 있다. */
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
            statement.execute("SET search_path TO " + schema);
        }
        return connection;
    }

    private static UUID insertSettings(Connection connection, String defaultMode) throws SQLException {
        UUID userId = UUID.randomUUID();
        try (PreparedStatement statement =
                connection.prepareStatement("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, ?)")) {
            statement.setObject(1, userId);
            statement.setString(2, "재영-" + userId.toString().substring(0, 8));
            statement.setString(3, "Asia/Seoul");
            statement.executeUpdate();
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO automation_settings (user_id, default_mode, minimum_confidence) VALUES (?, ?, ?)")) {
            statement.setObject(1, userId);
            statement.setString(2, defaultMode);
            statement.setDouble(3, 0.85);
            statement.executeUpdate();
        }
        return userId;
    }

    private static void insertSourceOverride(Connection connection, UUID userId, String sourceKind, String mode)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO automation_source_overrides (user_id, source_kind, mode) VALUES (?, ?, ?)")) {
            statement.setObject(1, userId);
            statement.setString(2, sourceKind);
            statement.setString(3, mode);
            statement.executeUpdate();
        }
    }

    private static UUID insertConnection(Connection connection, UUID userId) throws SQLException {
        UUID connectionId = UUID.randomUUID();
        try (PreparedStatement statement = connection.prepareStatement(
                """
                INSERT INTO integration_connections
                    (id, user_id, provider_key, external_account_id, status, connected_at)
                VALUES (?, ?, 'webex', ?, 'CONNECTED', NOW())
                """)) {
            statement.setObject(1, connectionId);
            statement.setObject(2, userId);
            statement.setString(3, "webex-" + connectionId);
            statement.executeUpdate();
        }
        return connectionId;
    }

    private static void insertConnectionOverride(Connection connection, UUID userId, UUID connectionId, String mode)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO automation_connection_overrides (user_id, connection_id, mode) VALUES (?, ?, ?)")) {
            statement.setObject(1, userId);
            statement.setObject(2, connectionId);
            statement.setString(3, mode);
            statement.executeUpdate();
        }
    }

    private static String defaultModeOf(Connection connection, UUID userId) throws SQLException {
        return single(connection, "SELECT default_mode FROM automation_settings WHERE user_id = ?", userId, null);
    }

    private static String sourceModeOf(Connection connection, UUID userId, String sourceKind) throws SQLException {
        return single(
                connection,
                "SELECT mode FROM automation_source_overrides WHERE user_id = ? AND source_kind = ?",
                userId,
                sourceKind);
    }

    private static String connectionModeOf(Connection connection, UUID userId, UUID connectionId) throws SQLException {
        return single(
                connection,
                "SELECT mode FROM automation_connection_overrides WHERE user_id = ? AND connection_id = ?",
                userId,
                connectionId);
    }

    private static String single(Connection connection, String sql, UUID userId, Object second) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, userId);
            if (second != null) {
                statement.setObject(2, second);
            }
            try (ResultSet rows = statement.executeQuery()) {
                assertThat(rows.next()).as("행이 있어야 한다: %s", sql).isTrue();
                return rows.getString(1);
            }
        }
    }
}
