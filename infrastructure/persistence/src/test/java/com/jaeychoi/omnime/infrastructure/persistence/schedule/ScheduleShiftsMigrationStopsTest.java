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
 * 재설계 PR-C 마이그레이션이 읽던 모양과 다른 줄을 만나면 조용히 버리지 않고 멈추는지(L1, 설계 12절). 경우마다 빈 DB에 고정 데이터를 넣고 그 경우의
 * 깨진 줄을 하나 더한 뒤 올린다 — 예외로 멈추고, 한 트랜잭션이라 옮기기 전 모양(일정의 근무 칸·roster_id, 연장의 user_id)이 그대로 남아야 한다(앞
 * 마이그레이션 PR-A·B는 이미 올라가 있다).
 */
class ScheduleShiftsMigrationStopsTest {

    /** 이름 → 깨는 문장(옮기기 전 스키마) · 멈출 때 내는 글의 한 토막. */
    static Map<String, String[]> cases() {
        return Map.of(
                "an overtime key that is not the schedule owner",
                new String[] {
                    "INSERT INTO shift_overtimes (schedule_id, user_id, minutes, side)"
                            + " VALUES ('5c000000-0000-4000-8000-000000000201', 'a1000000-0000-4000-8000-000000000001', 10, 'AFTER')",
                    "duplicate or not the owner"
                },
                "an end question of someone else",
                new String[] {
                    "UPDATE shift_overtime_asks SET user_id = 'a1000000-0000-4000-8000-000000000001'"
                            + " WHERE schedule_id = '5c000000-0000-4000-8000-000000000205'",
                    "duplicate or not the owner"
                },
                "a personal shift on a team schedule",
                new String[] {
                    "UPDATE schedules SET shift_code = 'D', shift_name = '데이', shift_date = CURRENT_DATE"
                            + " WHERE id = '5c000000-0000-4000-8000-000000000405'",
                    "also team or roster schedules"
                },
                "a personal shift on someone else's shift type",
                new String[] {
                    "INSERT INTO category_shift_types (id, category_id, name, code, start_time, end_time, break_minutes, night,"
                            + " sort_order) VALUES ('5f000001-0000-4000-8000-000000000001', 'ca000001-0000-4000-8000-000000000006',"
                            + " '데이', 'D', '07:00', '15:00', 30, FALSE, 0);"
                            + " UPDATE schedules SET shift_type_id = '5f000001-0000-4000-8000-000000000001'"
                            + " WHERE id = '5c000000-0000-4000-8000-000000000205'",
                    "not their owner's"
                },
                "a roster schedule no cell links",
                new String[] {
                    "UPDATE schedules SET roster_id = '0f000000-0000-4000-8000-000000000001'"
                            + " WHERE id = '5c000000-0000-4000-8000-000000000401'",
                    "roster schedules without a roster cell"
                },
                "a personal copy without a name",
                new String[] {
                    "UPDATE schedules SET shift_name = NULL WHERE id = '5c000000-0000-4000-8000-000000000205'",
                    "copied values the shift types cannot hold"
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

            assertThat(jdbc.queryForObject("SELECT to_regclass('schedule_shifts') IS NULL", Boolean.class))
                    .as("되돌려 새 표가 없다")
                    .isTrue();
            assertThat(jdbc.queryForObject(
                            "SELECT COUNT(*) FROM information_schema.columns WHERE table_name = 'schedules'"
                                    + " AND column_name IN ('shift_code', 'roster_id')",
                            Long.class))
                    .isEqualTo(2L);
            assertThat(jdbc.queryForObject(
                            "SELECT COUNT(*) FROM information_schema.columns WHERE table_name = 'shift_overtimes'"
                                    + " AND column_name = 'user_id'",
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
