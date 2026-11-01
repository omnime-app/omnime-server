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
 * 재설계 PR-B 마이그레이션이 읽던 모양과 다른 줄을 만나면 조용히 버리지 않고 멈추는지(L1, 설계 12절). 경우마다 빈 DB에 고정 데이터를 넣고 그 경우의
 * 깨진 줄을 하나 더한 뒤 올린다 — 예외로 멈추고, 한 트랜잭션이라 옮기기 전 모양(roster_assignments)이 그대로 남아야 한다(앞 마이그레이션
 * PR-A는 이미 올라가 있다).
 */
class RosterCellsMigrationStopsTest {

    private static final String CAFE = "0f000000-0000-4000-8000-000000000001";

    /** 이름 → 깨는 문장(옮기기 전 스키마) · 멈출 때 내는 글의 한 토막. */
    static Map<String, String[]> cases() {
        return Map.of(
                "status and published revision disagree",
                new String[] {"UPDATE rosters SET status = 'EDITING' WHERE id = '" + CAFE + "'", "disagree"},
                "cells beyond the draft revision",
                new String[] {
                    "INSERT INTO roster_assignments (id, roster_id, revision, user_id, work_date, shift_id, position_id, origin,"
                            + " created_at, updated_at) SELECT gen_random_uuid(), roster_id, 5, user_id, work_date, shift_id,"
                            + " position_id, origin, now(), now() FROM roster_assignments"
                            + " WHERE id = '0a000000-0000-4000-8000-000000000406'",
                    "beyond the draft revision"
                },
                "a draft cell links a schedule",
                new String[] {
                    "UPDATE roster_assignments SET schedule_id = '5c000000-0000-4000-8000-000000000509'"
                            + " WHERE id = '0a000000-0000-4000-8000-000000000406'",
                    "draft roster assignments link a schedule"
                },
                "two published cells link one schedule",
                new String[] {
                    "UPDATE roster_assignments SET schedule_id = '5c000000-0000-4000-8000-000000000508'"
                            + " WHERE id = '0a000000-0000-4000-8000-000000000302'",
                    "two cells of one published revision"
                },
                "an undo snapshot without its applied time",
                new String[] {
                    "UPDATE roster_candidates SET applied_at = NULL WHERE id = 'cd000000-0000-4000-8000-000000000002'",
                    "undo snapshot and applied time disagree"
                },
                "a candidate cell without its person",
                new String[] {
                    "UPDATE roster_candidates SET assignments = assignments #- '{0,userId}'"
                            + " WHERE id = 'cd000000-0000-4000-8000-000000000001'",
                    "unexpected shape"
                },
                "a candidate cell of a purged person",
                new String[] {
                    "UPDATE roster_candidates SET assignments = jsonb_set(assignments, '{0,userId}',"
                            + " '\"a1000000-0000-4000-8000-0000000000ee\"') WHERE id = 'cd000000-0000-4000-8000-000000000001'",
                    "cannot keep"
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
            JdbcTemplate jdbc = new JdbcTemplate(
                    new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));
            jdbc.execute(cases().get(name)[0]);

            assertThatThrownBy(() -> migrate(postgres, MigrationVersion.LATEST))
                    .isInstanceOf(FlywayException.class)
                    .hasStackTraceContaining(cases().get(name)[1]);

            assertThat(jdbc.queryForObject("SELECT to_regclass('roster_assignments') IS NOT NULL", Boolean.class))
                    .as("되돌려 옛 표가 남는다")
                    .isTrue();
            assertThat(jdbc.queryForObject("SELECT to_regclass('roster_cells') IS NULL", Boolean.class))
                    .isTrue();
            assertThat(jdbc.queryForObject(
                            "SELECT COUNT(*) FROM information_schema.columns WHERE table_name = 'roster_candidates'"
                                    + " AND column_name = 'assignments'",
                            Long.class))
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
