package com.jaeychoi.omnime.infrastructure.persistence.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import com.jaeychoi.omnime.infrastructure.persistence.BlankPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.ProdShapeWorld;

/**
 * 재설계 PR-D 마이그레이션이 읽던 모양과 다른 줄을 만나면 조용히 버리지 않고 멈추는지(L1, 설계 12절). 경우마다 빈 DB에 고정 데이터를 넣고 PR-C까지
 * 올린 뒤 깨진 줄을 하나 더해 끝까지 올린다 — 예외로 멈추고, 한 트랜잭션이라 옮기기 전 모양(일정의 모임 칸·deleted_team_id·teams.purge_at·트리거)이
 * 그대로 남아야 한다.
 */
class TeamsMigrationStopsTest {

    private static final String BEFORE_D = "20261101.2100";

    /** 이름 → 깨는 문장(PR-C 뒤 스키마) · 멈출 때 내는 글의 한 토막. */
    static Map<String, String[]> cases() {
        return Map.of(
                "a purge time that is not the delete request + 7 days",
                new String[] {
                    "UPDATE teams SET purge_at = purge_at + interval '1 day' WHERE id = '7e000000-0000-4000-8000-000000000003'",
                    "purge time is not the delete request + 7 days"
                },
                "a purged team schedule missing its team fields",
                new String[] {
                    "UPDATE schedules SET team_participants_can_edit = NULL WHERE id = '5c000000-0000-4000-8000-000000000451'",
                    "missing their team fields"
                },
                "a schedule with both a team and a purged team",
                new String[] {
                    "UPDATE schedules SET deleted_team_id = '7e000000-0000-4000-8000-000000000006'"
                            + " WHERE id = '5c000000-0000-4000-8000-000000000406'",
                    "both a team and a purged team"
                },
                "a purged team id that still has a teams row",
                new String[] {
                    "UPDATE schedules SET deleted_team_id = '7e000000-0000-4000-8000-000000000002', deleted_at = now(),"
                            + " deleted_via = 'TEAM_DELETED', team_audience = 'ALL', team_apply_open = TRUE,"
                            + " team_category_type = 'PLAIN', team_participants_can_edit = FALSE"
                            + " WHERE id = '5c000000-0000-4000-8000-000000000101'",
                    "still have a teams row"
                },
                "a roster shift open to applications",
                new String[] {
                    "UPDATE schedules SET team_apply_open = TRUE WHERE id = '5c000000-0000-4000-8000-000000000507'",
                    "not for selected members with applications closed"
                },
                "a roster member removed by the owner who is no longer in the team",
                new String[] {
                    "DELETE FROM team_members WHERE team_id = '7e000000-0000-4000-8000-000000000001'"
                            + " AND user_id = 'a1000000-0000-4000-8000-000000000004'",
                    "reason does not follow team membership"
                },
                "a roster member who left the team but is still a member",
                new String[] {
                    "INSERT INTO team_members (team_id, user_id, role, joined_at, joined_generation)"
                            + " VALUES ('7e000000-0000-4000-8000-000000000001', 'a1000000-0000-4000-8000-000000000005',"
                            + " 'MEMBER', now() - interval '100 days', 1)",
                    "reason does not follow team membership"
                });
    }

    static Iterable<String> names() {
        return cases().keySet().stream().sorted().toList();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("names")
    void stopsAndLeavesTheOldShape(String name) throws SQLException {
        BlankPostgres postgres = new BlankPostgres();
        postgres.start();
        try {
            try (Connection connection = connect(postgres);
                    Statement statement = connection.createStatement()) {
                statement.execute("CREATE EXTENSION IF NOT EXISTS vector SCHEMA public");
            }
            migrate(postgres, MigrationVersion.fromVersion(ProdShapeWorld.SCHEMA_VERSION));
            try (Connection connection = connect(postgres)) {
                ProdShapeWorld.load(connection, ProdShapeWorld.today());
            }
            migrate(postgres, MigrationVersion.fromVersion(BEFORE_D));
            JdbcTemplate jdbc = new JdbcTemplate(
                    new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));
            jdbc.execute(cases().get(name)[0]);

            assertThatThrownBy(() -> migrate(postgres, MigrationVersion.LATEST))
                    .isInstanceOf(FlywayException.class)
                    .hasStackTraceContaining(cases().get(name)[1]);

            assertThat(jdbc.queryForObject("SELECT to_regclass('team_schedules') IS NULL", Boolean.class))
                    .as("되돌려 새 표가 없다")
                    .isTrue();
            assertThat(jdbc.queryForObject(
                            "SELECT COUNT(*) FROM information_schema.columns WHERE (table_name = 'schedules'"
                                    + " AND column_name IN ('team_id', 'deleted_team_id'))"
                                    + " OR (table_name = 'teams' AND column_name = 'purge_at')",
                            Long.class))
                    .isEqualTo(3L);
            assertThat(jdbc.queryForObject(
                            "SELECT COUNT(*) FROM pg_trigger WHERE tgname = 'mark_team_schedules_deleted'", Long.class))
                    .isEqualTo(1L);
        } finally {
            postgres.stop();
        }
    }

    private static void migrate(BlankPostgres postgres, MigrationVersion target) {
        Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations(MigrationLocations.all())
                .target(target)
                .load()
                .migrate();
    }

    private static Connection connect(BlankPostgres postgres) throws SQLException {
        return DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
    }
}
