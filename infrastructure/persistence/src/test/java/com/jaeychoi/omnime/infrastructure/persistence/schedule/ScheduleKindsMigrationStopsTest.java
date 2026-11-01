package com.jaeychoi.omnime.infrastructure.persistence.schedule;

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
 * 재설계 PR-E 마이그레이션이 읽던 모양과 다른 줄을 만나면 조용히 버리지 않고 멈추는지(L1, 설계 12절). 경우마다 빈 DB에 고정 데이터를 넣고 PR-D까지
 * 올린 뒤 깨진 줄을 하나 더해 끝까지 올린다 — 예외로 멈추고, 한 트랜잭션이라 옮기기 전 모양(일정의 출처·상태·기념일·마지막 수정 칸, 완료 기록)이
 * 그대로 남아야 한다.
 */
class ScheduleKindsMigrationStopsTest {

    private static final String BEFORE_E = "20261101.2300";

    /** 이름 → 깨는 문장(PR-D 뒤 스키마) · 멈출 때 내는 글의 한 토막. */
    static Map<String, String[]> cases() {
        return Map.of(
                "a cancelled schedule",
                new String[] {
                    "UPDATE schedules SET status = 'CANCELLED' WHERE id = '5c000000-0000-4000-8000-000000000101'",
                    "status is not ACTIVE"
                },
                "a read-only schedule that is not a calendar import",
                new String[] {
                    "UPDATE schedules SET read_only = TRUE WHERE id = '5c000000-0000-4000-8000-000000000101'",
                    "read-only schedules that are not calendar imports"
                },
                "a manual schedule carrying an interpretation",
                new String[] {
                    "UPDATE schedules SET interpretation_id = '1a000000-0000-4000-8000-000000000001'"
                            + " WHERE id = '5c000000-0000-4000-8000-000000000101'",
                    "carrying an interpretation or messenger origin"
                },
                "a calendar schedule carrying a messenger room",
                new String[] {
                    "UPDATE schedules SET source_platform = 'discord', source_room_id = 'ROOM-X'"
                            + " WHERE id = '5c000000-0000-4000-8000-000000000115'",
                    "carrying an interpretation or messenger origin"
                },
                "anniversary fields on a plain schedule",
                new String[] {
                    "UPDATE schedules SET recurrence_rule = 'YEARLY', anniversary_since_year = 2020"
                            + " WHERE id = '5c000000-0000-4000-8000-000000000101'",
                    "kind is set and not ANNIVERSARY"
                },
                "half a last edit",
                new String[] {
                    "UPDATE schedules SET content_updated_at = NULL WHERE id = '5c000000-0000-4000-8000-000000000114'",
                    "half a last edit"
                },
                "a step check of another schedule's step",
                new String[] {
                    "UPDATE schedule_step_checks SET schedule_id = '5c000000-0000-4000-8000-000000000103'"
                            + " WHERE step_id = '57000000-0000-4000-8000-000000000004'",
                    "step checks whose schedule is not the step's"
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
            migrate(postgres, MigrationVersion.fromVersion(BEFORE_E));
            JdbcTemplate jdbc = new JdbcTemplate(
                    new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));
            jdbc.execute(cases().get(name)[0]);

            assertThatThrownBy(() -> migrate(postgres, MigrationVersion.LATEST))
                    .isInstanceOf(FlywayException.class)
                    .hasStackTraceContaining(cases().get(name)[1]);

            assertThat(jdbc.queryForObject("SELECT to_regclass('schedule_origins') IS NULL", Boolean.class))
                    .as("되돌려 새 표가 없다")
                    .isTrue();
            assertThat(jdbc.queryForObject(
                            "SELECT COUNT(*) FROM information_schema.columns WHERE table_name = 'schedules'"
                                    + " AND column_name IN ('status', 'source', 'read_only', 'anniversary_since_year', 'updated_by')",
                            Long.class))
                    .isEqualTo(5L);
            assertThat(jdbc.queryForObject("SELECT to_regclass('schedule_completions') IS NOT NULL", Boolean.class))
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
