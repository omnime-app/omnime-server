package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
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
 * 참여자 편집 칸(V20261009_1756). 이미 있는 모임 일정은 참 — 지금까지처럼 참여자가 고친다. 개인 일정은 비어 있다. 배포하는 순간
 * 참여자의 고치기가 막히면 안 된다.
 */
@Testcontainers
class TeamScheduleParticipantsCanEditMigrationTest {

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
    void letsParticipantsOfExistingTeamSchedulesKeepEditing() throws SQLException {
        String schema = "participants_can_edit";
        migrate(schema, MigrationVersion.fromVersion("20261008.1040"));
        UUID teamSchedule;
        UUID personal;
        try (Connection connection = connect(schema)) {
            UUID userId = insertUser(connection);
            UUID teamId = insertTeam(connection);
            teamSchedule = insertSchedule(connection, userId);
            personal = insertSchedule(connection, userId);
            try (PreparedStatement statement = connection.prepareStatement(
                    """
                    UPDATE schedules SET team_id = ?, team_audience = 'ALL', team_apply_open = TRUE,
                           team_category_type = 'PLAIN'
                     WHERE id = ?
                    """)) {
                statement.setObject(1, teamId);
                statement.setObject(2, teamSchedule);
                statement.executeUpdate();
            }
        }

        migrate(schema, MigrationVersion.LATEST);

        try (Connection connection = connect(schema)) {
            assertThat(participantsCanEditOf(connection, teamSchedule)).isTrue();
            assertThat(participantsCanEditOf(connection, personal)).isNull();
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
            statement.setString(2, "민지-" + userId);
            statement.executeUpdate();
        }
        return userId;
    }

    private static UUID insertTeam(Connection connection) throws SQLException {
        UUID teamId = UUID.randomUUID();
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO teams (id, name_enc, color, created_at, updated_at) VALUES (?, ?, '#6366F2', now(), now())")) {
            statement.setObject(1, teamId);
            statement.setBytes(2, new byte[] {1, 1, 6, 7});
            statement.executeUpdate();
        }
        return teamId;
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

    private static Boolean participantsCanEditOf(Connection connection, UUID scheduleId) throws SQLException {
        try (PreparedStatement statement =
                // 재설계 PR-D가 칸을 모임 곁 줄(team_schedules)로 옮겼다 — 끝까지 올린 뒤에는 그 줄로 읽는다. 줄이 없으면 개인 일정이다.
                connection.prepareStatement("SELECT participants_can_edit FROM team_schedules WHERE schedule_id = ?")) {
            statement.setObject(1, scheduleId);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? rows.getObject(1, Boolean.class) : null;
            }
        }
    }
}
