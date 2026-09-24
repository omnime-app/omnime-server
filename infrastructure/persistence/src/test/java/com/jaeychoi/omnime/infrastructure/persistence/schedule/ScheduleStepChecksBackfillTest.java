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
 * 하위 작업 회차 체크 표의 되채움(V20260925_0223). 반복 일정의 계열 공유 체크는 "체크한 날(일정 시간대)"의 회차로 옮기고 계열
 * 칸을 비운다. 반복하지 않는 일정은 손대지 않는다.
 */
@Testcontainers
class ScheduleStepChecksBackfillTest {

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
    void movesOnlyRecurringChecksToTheDayTheyWereMade() throws SQLException {
        String schema = "step_checks_backfill";
        migrate(schema, MigrationVersion.fromVersion("20260925.0201"));
        UUID recurringStep = UUID.randomUUID();
        UUID oneOffStep = UUID.randomUUID();
        UUID recurring;
        try (Connection connection = connect(schema)) {
            UUID userId = insertUser(connection);
            recurring = insertSchedule(connection, userId, "WEEKLY");
            UUID oneOff = insertSchedule(connection, userId, "NONE");
            // 서울 9/28 01:30 — UTC로는 9/27이다. 날은 일정 시간대로 센다.
            insertStep(connection, recurringStep, recurring, OffsetDateTime.parse("2026-09-27T16:30:00Z"));
            insertStep(connection, oneOffStep, oneOff, OffsetDateTime.parse("2026-09-27T16:30:00Z"));
        }

        migrate(schema, MigrationVersion.LATEST);

        try (Connection connection = connect(schema)) {
            assertThat(doneAtOf(connection, recurringStep))
                    .as("반복 일정의 계열 칸은 비워진다")
                    .isNull();
            assertThat(doneAtOf(connection, oneOffStep)).as("반복하지 않는 일정은 그대로").isNotNull();
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT schedule_id, occurrence_date FROM schedule_step_checks WHERE step_id = ?")) {
                statement.setObject(1, recurringStep);
                try (ResultSet rows = statement.executeQuery()) {
                    assertThat(rows.next()).isTrue();
                    assertThat(rows.getObject(1, UUID.class)).isEqualTo(recurring);
                    assertThat(rows.getObject(2, LocalDate.class)).isEqualTo(LocalDate.of(2026, 9, 28));
                    assertThat(rows.next()).isFalse();
                }
            }
            try (PreparedStatement statement =
                    connection.prepareStatement("SELECT count(*) FROM schedule_step_checks WHERE step_id = ?")) {
                statement.setObject(1, oneOffStep);
                try (ResultSet rows = statement.executeQuery()) {
                    rows.next();
                    assertThat(rows.getInt(1)).isZero();
                }
            }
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

    private static UUID insertUser(Connection connection) throws SQLException {
        UUID userId = UUID.randomUUID();
        try (PreparedStatement statement =
                connection.prepareStatement("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')")) {
            statement.setObject(1, userId);
            statement.setString(2, "재영-" + userId);
            statement.executeUpdate();
        }
        return userId;
    }

    private static UUID insertSchedule(Connection connection, UUID userId, String rule) throws SQLException {
        UUID scheduleId = UUID.randomUUID();
        try (PreparedStatement statement = connection.prepareStatement(
                """
                INSERT INTO schedules (id, user_id, title_enc, start_at, timezone, status, recurrence_rule)
                VALUES (?, ?, ?, ?, 'Asia/Seoul', 'ACTIVE', ?)
                """)) {
            statement.setObject(1, scheduleId);
            statement.setObject(2, userId);
            statement.setBytes(3, new byte[] {1, 1, 2, 3});
            statement.setObject(4, OffsetDateTime.parse("2026-09-21T01:00:00Z"));
            statement.setString(5, rule);
            statement.executeUpdate();
        }
        return scheduleId;
    }

    private static void insertStep(Connection connection, UUID stepId, UUID scheduleId, OffsetDateTime doneAt)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO schedule_steps (id, schedule_id, title_enc, sort_order, done_at) VALUES (?, ?, ?, 0, ?)")) {
            statement.setObject(1, stepId);
            statement.setObject(2, scheduleId);
            statement.setBytes(3, new byte[] {1, 1, 4, 5});
            statement.setObject(4, doneAt);
            statement.executeUpdate();
        }
    }

    private static OffsetDateTime doneAtOf(Connection connection, UUID stepId) throws SQLException {
        try (PreparedStatement statement =
                connection.prepareStatement("SELECT done_at FROM schedule_steps WHERE id = ?")) {
            statement.setObject(1, stepId);
            try (ResultSet rows = statement.executeQuery()) {
                rows.next();
                return rows.getObject(1, OffsetDateTime.class);
            }
        }
    }
}
