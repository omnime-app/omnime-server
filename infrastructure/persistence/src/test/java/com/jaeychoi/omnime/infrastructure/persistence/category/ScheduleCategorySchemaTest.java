package com.jaeychoi.omnime.infrastructure.persistence.category;

import static org.assertj.core.api.Assertions.assertThat;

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
 * Flyway가 소유한 계약 중 Java 코드만 봐서는 알 수 없는 것을 실제 Postgres에 걸어 확인한다 — 카테고리를
 * 지웠을 때 그 일정이 어떻게 되는지, 그리고 팔레트 이름이 헥스로 옮겨졌는지.
 *
 * <p>테스트마다 자기 스키마에서 마이그레이션을 돌리므로 서로 간섭하지 않는다.
 */
@Testcontainers
class ScheduleCategorySchemaTest {

    @Container
    private static final BlankPostgres POSTGRES = new BlankPostgres();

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

    /**
     * 일정이 든 종류는 DB가 몰래 비우지 않는다(재설계 PR-E 7절 — SET NULL이면 근무·기념일 곁 줄이 남는다). 종류 지우기 코드가 지운 일정까지 종류를
     * 먼저 비우고 곁 줄을 정리한 뒤 지운다({@code JpaScheduleCategoryRepository.deleteById}, 시험 {@code CategoryShiftTypesPersistenceTest}).
     */
    @Test
    void aCategoryWithSchedulesCannotBeDeletedBehindTheCodesBack() throws SQLException {
        String schema = "category_deletion";
        migrate(schema, MigrationVersion.LATEST);

        try (Connection connection = connect(schema)) {
            UUID userId = insertUser(connection);
            UUID categoryId = insertCategory(connection, userId, "회의", "#6366F2");
            UUID scheduleId = insertSchedule(connection, userId, categoryId);

            org.assertj.core.api.Assertions.assertThatThrownBy(
                            () -> delete(connection, "DELETE FROM schedule_categories WHERE id = ?", categoryId))
                    .isInstanceOf(SQLException.class)
                    .hasMessageContaining("schedules_category_id_fkey");

            delete(connection, "UPDATE schedules SET category_id = NULL WHERE id = ?", scheduleId);
            delete(connection, "DELETE FROM schedule_categories WHERE id = ?", categoryId);
            assertThat(count(connection, "SELECT count(*) FROM schedules WHERE id = ?", scheduleId))
                    .as("비운 뒤에는 지울 수 있고 일정은 남는다")
                    .isEqualTo(1);
            assertThat(categoryIdOf(connection, scheduleId)).isNull();
        }
    }

    @Test
    void convertsPaletteColorNamesToHex() throws SQLException {
        String schema = "palette_to_hex";
        migrate(schema, MigrationVersion.fromVersion("17"));

        UUID userId;
        try (Connection connection = connect(schema)) {
            userId = insertUser(connection);
            insertCategory(connection, userId, "회의", "INDIGO");
            insertCategory(connection, userId, "마감", "ORANGE");
            insertCategory(connection, userId, "스터디", "TEAL");
        }

        migrate(schema, MigrationVersion.LATEST);

        try (Connection connection = connect(schema)) {
            // 마지막 줄은 지금 회원에게 근무를 넣는 마이그레이션(V20261031_2012)이 더한 것이다.
            assertThat(colorsOf(connection, userId))
                    .containsExactlyInAnyOrder("#6366F2", "#F2941A", "#1AA6AD", "#637387");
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

    private static UUID insertUser(Connection connection) throws SQLException {
        UUID userId = UUID.randomUUID();
        try (PreparedStatement statement =
                connection.prepareStatement("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, ?)")) {
            statement.setObject(1, userId);
            statement.setString(2, "재영");
            statement.setString(3, "Asia/Seoul");
            statement.executeUpdate();
        }
        return userId;
    }

    private static UUID insertCategory(Connection connection, UUID userId, String name, String color)
            throws SQLException {
        UUID categoryId = UUID.randomUUID();
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO schedule_categories (id, user_id, name, color, sort_order) VALUES (?, ?, ?, ?, ?)")) {
            statement.setObject(1, categoryId);
            statement.setObject(2, userId);
            statement.setString(3, name);
            statement.setString(4, color);
            statement.setInt(5, 0);
            statement.executeUpdate();
        }
        return categoryId;
    }

    private static UUID insertSchedule(Connection connection, UUID userId, UUID categoryId) throws SQLException {
        UUID scheduleId = UUID.randomUUID();
        try (PreparedStatement statement = connection.prepareStatement(
                """
                INSERT INTO schedules (id, user_id, title_enc, start_at, timezone, category_id)
                VALUES (?, ?, ?, ?, ?, ?)
                """)) {
            statement.setObject(1, scheduleId);
            statement.setObject(2, userId);
            statement.setBytes(3, new byte[] {1, 1, 2, 3});
            statement.setObject(4, OffsetDateTime.parse("2026-08-29T10:00:00Z"));
            statement.setString(5, "Asia/Seoul");
            statement.setObject(6, categoryId);
            statement.executeUpdate();
        }
        return scheduleId;
    }

    private static void delete(Connection connection, String sql, UUID id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, id);
            statement.executeUpdate();
        }
    }

    private static int count(Connection connection, String sql, UUID id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, id);
            try (ResultSet rows = statement.executeQuery()) {
                rows.next();
                return rows.getInt(1);
            }
        }
    }

    private static UUID categoryIdOf(Connection connection, UUID scheduleId) throws SQLException {
        try (PreparedStatement statement =
                connection.prepareStatement("SELECT category_id FROM schedules WHERE id = ?")) {
            statement.setObject(1, scheduleId);
            try (ResultSet rows = statement.executeQuery()) {
                rows.next();
                return rows.getObject(1, UUID.class);
            }
        }
    }

    private static List<String> colorsOf(Connection connection, UUID userId) throws SQLException {
        try (PreparedStatement statement =
                connection.prepareStatement("SELECT color FROM schedule_categories WHERE user_id = ?")) {
            statement.setObject(1, userId);
            try (ResultSet rows = statement.executeQuery()) {
                List<String> colors = new ArrayList<>();
                while (rows.next()) {
                    colors.add(rows.getString(1));
                }
                return colors;
            }
        }
    }
}
