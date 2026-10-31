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
 * 연장을 일정 줄의 칸 셋에서 {@code shift_overtimes} 표로 옮기는 마이그레이션(V20261031_2330). 앞 마이그레이션(V20261031_2049)까지 올린
 * 스키마에 칸 값이 있는 개인 근무를 넣고 나머지를 올려, 값이 그 일정 주인의 줄로 옮겨지고(메모의 잠근 바이트 그대로) 칸과 CHECK가 지워졌는지
 * 본다. 운영에는 아직 나가지 않아 옮길 값이 없을 것이지만, 있으면 잃지 않아야 한다.
 */
@Testcontainers
class ShiftOvertimesMigrationTest {

    /** 연장 칸 셋을 넣은 마이그레이션. 여기까지 올린 스키마가 이전 모양이다. */
    private static final MigrationVersion BEFORE = MigrationVersion.fromVersion("20261031.2049");

    private static final MigrationVersion AFTER = MigrationVersion.fromVersion("20261031.2330");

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
    void movesTheOvertimeColumnsIntoTheTableAndDropsThem() throws SQLException {
        String schema = "shift_overtimes_move";
        migrate(schema, BEFORE);

        UUID owner = UUID.randomUUID();
        UUID withNote = UUID.randomUUID();
        UUID withoutNote = UUID.randomUUID();
        UUID noOvertime = UUID.randomUUID();
        byte[] sealed = {9, 8, 7, 6, 5};
        try (Connection connection = connect(schema)) {
            insertUser(connection, owner);
            insertShift(connection, withNote, owner, LocalDate.parse("2026-11-03"));
            insertShift(connection, withoutNote, owner, LocalDate.parse("2026-11-04"));
            insertShift(connection, noOvertime, owner, LocalDate.parse("2026-11-05"));
            setOvertime(connection, withNote, 100, "AFTER", sealed);
            setOvertime(connection, withoutNote, 30, "BEFORE", null);
        }

        migrate(schema, AFTER);

        try (Connection connection = connect(schema)) {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT user_id, minutes, side, note_enc FROM shift_overtimes WHERE schedule_id = ?")) {
                statement.setObject(1, withNote);
                try (ResultSet row = statement.executeQuery()) {
                    assertThat(row.next()).isTrue();
                    assertThat(row.getObject("user_id", UUID.class)).isEqualTo(owner);
                    assertThat(row.getInt("minutes")).isEqualTo(100);
                    assertThat(row.getString("side")).isEqualTo("AFTER");
                    assertThat(row.getBytes("note_enc"))
                            .as("잠근 메모는 바이트 그대로 옮긴다")
                            .isEqualTo(sealed);
                }
                statement.setObject(1, withoutNote);
                try (ResultSet row = statement.executeQuery()) {
                    assertThat(row.next()).isTrue();
                    assertThat(row.getInt("minutes")).isEqualTo(30);
                    assertThat(row.getString("side")).isEqualTo("BEFORE");
                    assertThat(row.getBytes("note_enc")).isNull();
                }
            }
            assertThat(count(connection, "SELECT COUNT(*) FROM shift_overtimes"))
                    .isEqualTo(2);
            assertThat(count(
                            connection,
                            "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = '" + schema
                                    + "' AND table_name = 'schedules' AND column_name LIKE 'overtime%'"))
                    .isZero();
            assertThat(
                            count(
                                    connection,
                                    "SELECT COUNT(*) FROM information_schema.table_constraints WHERE table_schema = '"
                                            + schema
                                            + "' AND table_name = 'schedules' AND constraint_name LIKE 'ck_schedules_overtime%'"))
                    .isZero();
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

    private static void insertShift(Connection connection, UUID scheduleId, UUID userId, LocalDate day)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                """
                INSERT INTO schedules (id, user_id, title_enc, start_at, timezone, status, recurrence_rule,
                                       shift_code, shift_name, shift_date)
                VALUES (?, ?, ?, ?, 'Asia/Seoul', 'ACTIVE', 'NONE', 'D', '데이', ?)
                """)) {
            statement.setObject(1, scheduleId);
            statement.setObject(2, userId);
            statement.setBytes(3, new byte[] {1, 1, 2, 3});
            statement.setObject(4, OffsetDateTime.parse(day + "T07:00:00+09:00"));
            statement.setObject(5, day);
            statement.executeUpdate();
        }
    }

    private static void setOvertime(Connection connection, UUID scheduleId, int minutes, String side, byte[] note)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE schedules SET overtime_minutes = ?, overtime_side = ?, overtime_note_enc = ? WHERE id = ?")) {
            statement.setInt(1, minutes);
            statement.setString(2, side);
            statement.setBytes(3, note);
            statement.setObject(4, scheduleId);
            assertThat(statement.executeUpdate()).isEqualTo(1);
        }
    }

    private static int count(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet row = statement.executeQuery(sql)) {
            row.next();
            return row.getInt(1);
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
