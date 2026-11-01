package com.jaeychoi.omnime.infrastructure.persistence.roster;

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
 * 재설계 PR-A 마이그레이션이 조용히 건너뛰지 않고 멈추는지(L1, 설계 12절). 경우마다 빈 DB에 고정 데이터를 넣고 그 경우의 깨진 줄을 하나 더한 뒤
 * 올린다 — 예외로 멈추고, 한 트랜잭션이라 옮기기 전 모양(rules 칸, category_shift_types)이 그대로 남아야 한다.
 */
class ShiftTypesAndRosterRulesMigrationStopsTest {

    private static final String CAFE = "0f000000-0000-4000-8000-000000000001";

    static Map<String, String> cases() {
        return Map.of(
                "orphan shift in day demands",
                "UPDATE roster_day_demands SET shift_id = 'gone' WHERE count = 2",
                "orphan position in assignments",
                "UPDATE roster_assignments SET position_id = 'gone' WHERE id = '0a000000-0000-4000-8000-000000000301'",
                "orphan member position",
                "UPDATE roster_members SET position_ids = '{barista,gone}' WHERE roster_id = '" + CAFE
                        + "' AND user_id = 'a1000000-0000-4000-8000-000000000002'",
                "orphan shift in candidate JSON",
                "UPDATE roster_candidates SET assignments = jsonb_set(assignments, '{0,shiftId}', '\"gone\"')"
                        + " WHERE id = 'cd000000-0000-4000-8000-000000000001'",
                "orphan shift in undo JSON",
                "UPDATE roster_candidates SET previous_assignments = jsonb_set(previous_assignments, '{0,shiftId}', '\"gone\"')"
                        + " WHERE id = 'cd000000-0000-4000-8000-000000000002'",
                "shift of another roster in swap cells",
                "UPDATE roster_swap_cells SET roster_id = '0f000000-0000-4000-8000-000000000003', shift_id = 'missing'"
                        + " WHERE swap_id = '5e000000-0000-4000-8000-000000000001'",
                "rules without conditions",
                "UPDATE rosters SET rules = rules - 'conditions' WHERE id = '" + CAFE + "'",
                "rules of another version",
                "UPDATE rosters SET rules = jsonb_set(rules, '{version}', '2') WHERE id = '" + CAFE + "'");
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
            JdbcTemplate jdbc = new JdbcTemplate(
                    new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));
            jdbc.execute(cases().get(name));

            assertThatThrownBy(() -> migrate(postgres, MigrationVersion.LATEST))
                    .isInstanceOf(FlywayException.class)
                    .hasStackTraceContaining(name.startsWith("rules") ? "unexpected shape" : "orphans");

            assertThat(jdbc.queryForObject(
                            "SELECT COUNT(*) FROM information_schema.columns WHERE table_name = 'rosters' AND column_name = 'rules'",
                            Long.class))
                    .as("되돌려 옛 칸이 남는다")
                    .isEqualTo(1L);
            assertThat(jdbc.queryForObject("SELECT to_regclass('category_shift_types') IS NOT NULL", Boolean.class))
                    .isTrue();
            assertThat(jdbc.queryForObject("SELECT to_regclass('roster_positions') IS NULL", Boolean.class))
                    .isTrue();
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
