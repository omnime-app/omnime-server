package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.OffsetDateTime;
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
 * 개인 근무에 휴게를 복사해 두는 마이그레이션(V20261101_0649). 앞 마이그레이션까지 올린 스키마에 개인 근무를 넣고 나머지를 올려, 시간대가
 * 남아 있는 근무(지운 일정 포함)는 지금 시간대의 휴게로 채워지고, 시간대가 이미 지워진 근무와 평범한 일정은 비어 있는지 본다.
 */
@Testcontainers
class ShiftBreakMinutesMigrationTest {

    private static final MigrationVersion BEFORE = MigrationVersion.fromVersion("20261031.2330");

    private static final MigrationVersion AFTER = MigrationVersion.fromVersion("20261101.0649");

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
    void fillsTheBreakFromTheShiftTypeThePersonalShiftWasMadeWith() throws SQLException {
        String schema = "shift_break_minutes_fill";
        migrate(schema, BEFORE);

        UUID owner = UUID.randomUUID();
        UUID category = UUID.randomUUID();
        UUID day = UUID.randomUUID();
        UUID night = UUID.randomUUID();
        UUID dayShift = UUID.randomUUID();
        UUID deletedNightShift = UUID.randomUUID();
        UUID orphanShift = UUID.randomUUID();
        UUID plain = UUID.randomUUID();
        try (Connection connection = connect(schema)) {
            insertUser(connection, owner);
            insertCategory(connection, category, owner);
            insertShiftType(connection, day, category, "D", "07:00", "15:00", 45, 0);
            insertShiftType(connection, night, category, "N", "23:00", "07:00", 60, 1);
            insertSchedule(connection, dayShift, owner, day, "D", LocalDate.parse("2026-11-03"));
            insertSchedule(connection, deletedNightShift, owner, night, "N", LocalDate.parse("2026-11-04"));
            execute(
                    connection,
                    "UPDATE schedules SET deleted_at = NOW(), deleted_via = 'APP' WHERE id = '" + deletedNightShift
                            + "'");
            insertSchedule(connection, orphanShift, owner, null, "E", LocalDate.parse("2026-11-05"));
            insertSchedule(connection, plain, owner, null, null, null);
        }

        migrate(schema, AFTER);

        try (Connection connection = connect(schema)) {
            assertThat(breakOf(connection, dayShift)).isEqualTo(45);
            assertThat(breakOf(connection, deletedNightShift))
                    .as("지운 일정도 채운다 — 되살리면 같은 합계")
                    .isEqualTo(60);
            assertThat(breakOf(connection, orphanShift))
                    .as("시간대가 이미 지워진 근무는 알 수 없어 비운다")
                    .isNull();
            assertThat(breakOf(connection, plain)).isNull();
        }
    }

    private static Integer breakOf(Connection connection, UUID scheduleId) throws SQLException {
        try (PreparedStatement statement =
                connection.prepareStatement("SELECT shift_break_minutes FROM schedules WHERE id = ?")) {
            statement.setObject(1, scheduleId);
            try (ResultSet row = statement.executeQuery()) {
                assertThat(row.next()).isTrue();
                return row.getObject(1, Integer.class);
            }
        }
    }

    private static void insertUser(Connection connection, UUID userId) throws SQLException {
        try (PreparedStatement statement =
                connection.prepareStatement("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')")) {
            statement.setObject(1, userId);
            statement.setString(2, "근무하는 사람-" + userId);
            statement.executeUpdate();
        }
    }

    private static void insertCategory(Connection connection, UUID categoryId, UUID userId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO schedule_categories (id, user_id, name, color, sort_order, type)"
                        + " VALUES (?, ?, '근무', '#637387', 0, 'SHIFT')")) {
            statement.setObject(1, categoryId);
            statement.setObject(2, userId);
            statement.executeUpdate();
        }
    }

    private static void insertShiftType(
            Connection connection,
            UUID typeId,
            UUID categoryId,
            String code,
            String start,
            String end,
            int breakMinutes,
            int sortOrder)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                """
                INSERT INTO category_shift_types (id, category_id, name, code, start_time, end_time, break_minutes,
                                                  night, sort_order)
                VALUES (?, ?, ?, ?, ?::time, ?::time, ?, FALSE, ?)
                """)) {
            statement.setObject(1, typeId);
            statement.setObject(2, categoryId);
            statement.setString(3, "근무 " + code);
            statement.setString(4, code);
            statement.setString(5, start);
            statement.setString(6, end);
            statement.setInt(7, breakMinutes);
            statement.setInt(8, sortOrder);
            statement.executeUpdate();
        }
    }

    private static void insertSchedule(
            Connection connection, UUID scheduleId, UUID userId, UUID typeId, String code, LocalDate day)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                """
                INSERT INTO schedules (id, user_id, title_enc, start_at, timezone, status, recurrence_rule,
                                       shift_type_id, shift_code, shift_name, shift_date)
                VALUES (?, ?, ?, ?, 'Asia/Seoul', 'ACTIVE', 'NONE', ?, ?, ?, ?)
                """)) {
            statement.setObject(1, scheduleId);
            statement.setObject(2, userId);
            statement.setBytes(3, new byte[] {1, 1, 2, 3});
            statement.setObject(4, OffsetDateTime.parse((day == null ? "2026-11-06" : day) + "T07:00:00+09:00"));
            statement.setObject(5, typeId);
            statement.setString(6, code);
            statement.setString(7, code == null ? null : "근무 " + code);
            statement.setObject(8, day);
            statement.executeUpdate();
        }
    }

    private static void execute(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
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
            statement.execute("SET search_path TO " + schema + ", public");
        }
        return connection;
    }
}
