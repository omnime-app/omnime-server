package com.jaeychoi.omnime.infrastructure.persistence.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.PostgresImage;

/**
 * V38은 이미 저장된 행의 값을 바꾼다. 소문자로 내리지 못하면 같은 출처가 대소문자만 다른 두 키로
 * 갈라져 사용자의 재정의가 조용히 무시되므로, 실제 Postgres에 걸어 확인한다.
 */
@Testcontainers
class AutomationSourceOverrideSchemaTest {

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(PostgresImage.NAME);

    /**
     * 확장은 스키마가 아니라 데이터베이스에 하나뿐이다. 마이그레이션의
     * {@code CREATE EXTENSION IF NOT EXISTS}가 먼저 돌면 그 확장이 첫 테스트의 스키마에 들어가고, 그
     * 뒤의 스키마에서는 아무 일도 하지 않아 {@code vector} 타입이 보이지 않는다. 모든 스키마가 볼 수
     * 있도록 {@code public}에 미리 만들어 둔다.
     */
    @BeforeAll
    static void installTheVectorExtensionWhereEverySchemaCanSeeIt() throws SQLException {
        try (Connection connection = DriverManager.getConnection(
                        POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
                Statement statement = connection.createStatement()) {
            statement.execute("CREATE EXTENSION IF NOT EXISTS vector SCHEMA public");
        }
    }

    @Test
    void lowercasesTheStoredSourceKeysAndDropsAudioAndWidensTheColumn() throws SQLException {
        String schema = "automation_source_open_key";
        migrate(schema, MigrationVersion.fromVersion("37"));

        UUID userId;
        try (Connection connection = connect(schema)) {
            userId = insertSettings(connection);
            // 개발 DB에 실제로 들어 있는 네 행과 같은 모양이다.
            insertOverride(connection, userId, "WEBEX", "MANUAL");
            insertOverride(connection, userId, "IMAGE", "MANUAL");
            insertOverride(connection, userId, "TEXT", "MANUAL");
            insertOverride(connection, userId, "AUDIO", "MANUAL");
            // 소문자로 들어간 음성 행도 함께 사라져야 한다. 대문자와 PK가 다르므로 둘 다 남을 수 있고,
            // 지우기가 소문자화보다 뒤에 오면 두 행이 같은 키로 부딪혀 마이그레이션이 깨진다.
            insertOverride(connection, userId, "audio", "AUTOMATIC");
            assertThat(sourceKindLengthOf(connection, schema)).isEqualTo(16);
        }

        migrate(schema, MigrationVersion.LATEST);

        try (Connection connection = connect(schema)) {
            assertThat(sourceKindsOf(connection, userId))
                    .as("대문자 값이 provider_key와 같은 소문자 규칙으로 맞춰지고, 음성 행은 사라진다")
                    .containsExactly("image", "text", "webex");
            assertThat(modeOf(connection, userId, "webex"))
                    .as("정규화는 키만 건드린다. 모드는 그대로다")
                    .isEqualTo("MANUAL");
            assertThat(sourceKindLengthOf(connection, schema))
                    .as("integration_providers.provider_key와 같은 길이여야 제공자 키가 그대로 들어온다")
                    .isEqualTo(32);
        }
    }

    @Test
    void acceptsAProviderKeyTooLongForTheOldColumn() throws SQLException {
        String schema = "automation_source_long_key";
        migrate(schema, MigrationVersion.LATEST);

        String longKey = "a".repeat(32);
        try (Connection connection = connect(schema)) {
            UUID userId = insertSettings(connection);
            insertOverride(connection, userId, longKey, "AUTOMATIC");

            assertThat(sourceKindsOf(connection, userId)).containsExactly(longKey);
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

    private static UUID insertSettings(Connection connection) throws SQLException {
        UUID userId = UUID.randomUUID();
        try (PreparedStatement statement =
                connection.prepareStatement("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, ?)")) {
            statement.setObject(1, userId);
            statement.setString(2, "재영-" + userId);
            statement.setString(3, "Asia/Seoul");
            statement.executeUpdate();
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO automation_settings (user_id, default_mode, minimum_confidence) VALUES (?, ?, ?)")) {
            statement.setObject(1, userId);
            statement.setString(2, "SEMI_AUTOMATIC");
            statement.setDouble(3, 0.85);
            statement.executeUpdate();
        }
        return userId;
    }

    private static void insertOverride(Connection connection, UUID userId, String sourceKind, String mode)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO automation_source_overrides (user_id, source_kind, mode) VALUES (?, ?, ?)")) {
            statement.setObject(1, userId);
            statement.setString(2, sourceKind);
            statement.setString(3, mode);
            statement.executeUpdate();
        }
    }

    private static List<String> sourceKindsOf(Connection connection, UUID userId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT source_kind FROM automation_source_overrides WHERE user_id = ? ORDER BY source_kind")) {
            statement.setObject(1, userId);
            try (ResultSet rows = statement.executeQuery()) {
                List<String> sourceKinds = new ArrayList<>();
                while (rows.next()) {
                    sourceKinds.add(rows.getString(1));
                }
                return sourceKinds;
            }
        }
    }

    private static String modeOf(Connection connection, UUID userId, String sourceKind) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT mode FROM automation_source_overrides WHERE user_id = ? AND source_kind = ?")) {
            statement.setObject(1, userId);
            statement.setString(2, sourceKind);
            try (ResultSet rows = statement.executeQuery()) {
                rows.next();
                return rows.getString(1);
            }
        }
    }

    private static int sourceKindLengthOf(Connection connection, String schema) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                """
                SELECT character_maximum_length FROM information_schema.columns
                WHERE table_schema = ? AND table_name = 'automation_source_overrides'
                    AND column_name = 'source_kind'
                """)) {
            statement.setString(1, schema);
            try (ResultSet rows = statement.executeQuery()) {
                rows.next();
                return rows.getInt(1);
            }
        }
    }
}
