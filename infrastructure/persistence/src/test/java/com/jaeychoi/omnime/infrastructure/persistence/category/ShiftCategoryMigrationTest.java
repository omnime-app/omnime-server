package com.jaeychoi.omnime.infrastructure.persistence.category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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

import com.jaeychoi.omnime.domain.category.BuiltInCategory;
import com.jaeychoi.omnime.domain.category.CreateCategory;
import com.jaeychoi.omnime.infrastructure.persistence.BlankPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;

/**
 * 지금 회원 모두에게 ‘근무’를 넣는 마이그레이션(V20261031_2012). 익명화 전의 모든 회원(탈퇴 유예 포함)이 받고, 이름 ‘근무’가
 * 이미 있으면 건너뛰고, 그 사람 종류의 맨 끝 자리에 들어간다. 자리 범위는 0~255로 넓어진다.
 */
@Testcontainers
class ShiftCategoryMigrationTest {

    private static final String MIGRATION = "db/migration/2026/V20261031_2012__shift_category_type.sql";
    private static final MigrationVersion BEFORE = MigrationVersion.fromVersion("20261031.1030");

    @Container
    private static final BlankPostgres POSTGRES = new BlankPostgres();

    @BeforeAll
    static void installTheVectorExtensionWhereEverySchemaCanSeeIt() throws SQLException {
        try (Connection connection = DriverManager.getConnection(
                        POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
                Statement statement = connection.createStatement()) {
            statement.execute("CREATE EXTENSION IF NOT EXISTS vector SCHEMA public");
        }
    }

    @Test
    void givesEveryMemberNotYetAnonymizedOneShiftCategoryAtTheEnd() throws SQLException, IOException {
        String schema = "shift_category_backfill";
        migrate(schema, BEFORE);
        UUID fresh;
        UUID named;
        UUID withdrawing;
        UUID full;
        UUID twenty;
        UUID anonymized;
        UUID namedCategory;
        try (Connection connection = connect(schema)) {
            fresh = insertUser(connection, null, null);
            insertCategories(connection, fresh, 5);
            named = insertUser(connection, null, null);
            insertCategories(connection, named, 2);
            namedCategory = insertCategory(connection, named, "근무", "#E64545", "PLAIN", 7);
            withdrawing = insertUser(connection, OffsetDateTime.parse("2026-10-20T00:00:00Z"), null);
            insertCategories(connection, withdrawing, 3);
            full = insertUser(connection, null, null);
            insertCategories(connection, full, 19);
            twenty = insertUser(connection, null, null);
            insertCategories(connection, twenty, 20);
            anonymized = insertUser(
                    connection,
                    OffsetDateTime.parse("2026-08-01T00:00:00Z"),
                    OffsetDateTime.parse("2026-09-01T00:00:00Z"));
            insertCategories(connection, anonymized, 1);
        }

        migrate(schema, MigrationVersion.LATEST);

        try (Connection connection = connect(schema)) {
            assertThat(shiftOf(connection, fresh)).containsExactly("근무|#637387|SHIFT|SHIFT|5");
            assertThat(shiftOf(connection, withdrawing))
                    .as("탈퇴 유예 중인 사람도 받는다(Q1 ①)")
                    .containsExactly("근무|#637387|SHIFT|SHIFT|3");
            assertThat(shiftOf(connection, full))
                    .as("자리 0~18을 가진 사람은 19번에 — 범위를 넓히기 전에도 들어갔을 마지막 자리")
                    .containsExactly("근무|#637387|SHIFT|SHIFT|19");
            assertThat(shiftOf(connection, twenty))
                    .as("자리 0~19를 다 쓴 사람은 20번에 — 범위를 먼저 넓혀서 들어간다")
                    .containsExactly("근무|#637387|SHIFT|SHIFT|20");
            assertThat(shiftOf(connection, named))
                    .as("이미 ‘근무’가 있으면 건너뛴다 — 찾거나 바꾸지 않는다")
                    .containsExactly("근무|#E64545|PLAIN|null|7");
            assertThat(idOfNamed(connection, named)).isEqualTo(namedCategory);
            assertThat(shiftOf(connection, anonymized))
                    .as("익명화된 행은 계정이 아니라 기록이다")
                    .isEmpty();
            assertThat(count(connection, "SELECT count(*) FROM schedule_categories"))
                    .isEqualTo(6 + 3 + 4 + 20 + 21 + 1);

            // 두 번 돌려도 아무것도 늘지 않는다 — 모두 ‘근무’가 있어 ON CONFLICT로 넘어가고 확인도 통과한다.
            runTheBackfillAgain(connection);
            assertThat(count(connection, "SELECT count(*) FROM schedule_categories"))
                    .isEqualTo(55);
        }
    }

    /** 근무 색은 가입 시드와 같은 값이다. 자리표시자가 그대로 나가지 않게 파일에 적힌 값을 enum과 맞대 본다. */
    @Test
    void theBackfillColorIsTheSeedColor() throws IOException {
        String sql = migrationText();

        assertThat(BuiltInCategory.SHIFT.defaultColor()).matches("#[0-9A-F]{6}");
        assertThat(sql).contains("'근무', '" + BuiltInCategory.SHIFT.defaultColor() + "', 'SHIFT', 'SHIFT'");
        assertThat(sql).doesNotContain("#??????");
    }

    /** 자리 번호는 코드 상수와 같은 0~255다. Plus 30의 21번째가 DB 오류로 떨어지던 0~19가 아니다. */
    @Test
    void theSlotRangeMatchesTheCodeSlotCount() throws SQLException {
        String schema = "shift_slot_range";
        migrate(schema, MigrationVersion.LATEST);

        try (Connection connection = connect(schema)) {
            UUID userId = insertUser(connection, null, null);
            insertCategory(connection, userId, "스물", "#1AA6AD", "PLAIN", 20);
            insertCategory(connection, userId, "끝", "#1AA6AD", "PLAIN", CreateCategory.MAX_SORT_SLOTS - 1);
            insertCategory(connection, userId, "근무", "#637387", "SHIFT", 21);

            assertThatThrownBy(() ->
                            insertCategory(connection, userId, "넘침", "#1AA6AD", "PLAIN", CreateCategory.MAX_SORT_SLOTS))
                    .isInstanceOf(SQLException.class)
                    .hasMessageContaining("ck_schedule_categories_slot_range");
        }
    }

    private static void runTheBackfillAgain(Connection connection) throws SQLException, IOException {
        String sql = migrationText();
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql.substring(sql.indexOf("DO $$")));
        }
    }

    private static String migrationText() throws IOException {
        try (InputStream in = ShiftCategoryMigrationTest.class.getClassLoader().getResourceAsStream(MIGRATION)) {
            assertThat(in).as(MIGRATION).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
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
            statement.execute("SET search_path TO " + schema);
        }
        return connection;
    }

    private static UUID insertUser(Connection connection, OffsetDateTime deletedAt, OffsetDateTime anonymizedAt)
            throws SQLException {
        UUID userId = UUID.randomUUID();
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO users (id, nickname, timezone, deleted_at, anonymized_at) VALUES (?, ?, ?, ?, ?)")) {
            statement.setObject(1, userId);
            statement.setString(2, "u" + userId.toString().substring(0, 8));
            statement.setString(3, "Asia/Seoul");
            statement.setObject(4, deletedAt);
            statement.setObject(5, anonymizedAt);
            statement.executeUpdate();
        }
        return userId;
    }

    /** 자리 0부터 차례로 {@code count}개. */
    private static void insertCategories(Connection connection, UUID userId, int count) throws SQLException {
        for (int slot = 0; slot < count; slot++) {
            insertCategory(connection, userId, "c" + slot, "#1AA6AD", "PLAIN", slot);
        }
    }

    private static UUID insertCategory(
            Connection connection, UUID userId, String name, String color, String type, int sortOrder)
            throws SQLException {
        UUID categoryId = UUID.randomUUID();
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO schedule_categories (id, user_id, name, color, type, sort_order) VALUES (?, ?, ?, ?, ?, ?)")) {
            statement.setObject(1, categoryId);
            statement.setObject(2, userId);
            statement.setString(3, name);
            statement.setString(4, color);
            statement.setString(5, type);
            statement.setInt(6, sortOrder);
            statement.executeUpdate();
        }
        return categoryId;
    }

    /** 그 사람의 ‘근무’ 이름 종류를 "이름|색|성격|built_in_key|자리"로. */
    private static List<String> shiftOf(Connection connection, UUID userId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                """
                SELECT name, color, type, built_in_key, sort_order
                  FROM schedule_categories
                 WHERE user_id = ? AND (name = '근무' OR built_in_key = 'SHIFT')
                """)) {
            statement.setObject(1, userId);
            try (ResultSet rows = statement.executeQuery()) {
                List<String> found = new ArrayList<>();
                while (rows.next()) {
                    found.add(String.join(
                            "|",
                            rows.getString(1),
                            rows.getString(2),
                            rows.getString(3),
                            String.valueOf(rows.getString(4)),
                            String.valueOf(rows.getInt(5))));
                }
                return found;
            }
        }
    }

    private static UUID idOfNamed(Connection connection, UUID userId) throws SQLException {
        try (PreparedStatement statement =
                connection.prepareStatement("SELECT id FROM schedule_categories WHERE user_id = ? AND name = '근무'")) {
            statement.setObject(1, userId);
            try (ResultSet rows = statement.executeQuery()) {
                rows.next();
                return rows.getObject(1, UUID.class);
            }
        }
    }

    private static int count(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery(sql)) {
            rows.next();
            return rows.getInt(1);
        }
    }
}
