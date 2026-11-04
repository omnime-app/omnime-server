package com.jaeychoi.omnime.infrastructure.persistence.roster;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.infrastructure.persistence.BlankPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.ProdShapeChecks;
import com.jaeychoi.omnime.infrastructure.persistence.ProdShapeWorld;

/**
 * 근무표 짝을 근무 멤버 번호로 옮기는 마이그레이션(임시 멤버 서버 2, {@code V20261104_2247}). 운영 모양 고정 데이터를 서버 1
 * ({@code V20261104_2125})까지 올린 뒤 옛 모양(회원 번호) 짝을 심고 끝까지 올린다 — 고정 데이터 자체에는 짝이 없다.
 *
 * <ul>
 *   <li>두 사람이 모두 그 근무표의 근무 멤버(빠진 줄 포함)인 짝은 근무 멤버 번호로 옮겨지고 차례가 0부터 다시 매겨진다
 *   <li>근무 멤버가 아닌 사람(근무 규칙에서 복사해 온 모임 멤버)·빈 칸(탈퇴 파기)이 든 짝은 지워진다 — 지금도 계산에 안 쓰였다
 *   <li>근무 멤버를 지우면 그 사람이 든 짝이 외래 키로 함께 지워지고, 근무 멤버가 아닌 번호는 들어가지 못한다
 *   <li>점검 조회문이 모두 0줄
 * </ul>
 */
@Testcontainers
class RosterPairsMembersMigrationTest {

    @Container
    private static final BlankPostgres POSTGRES = new BlankPostgres();

    private static final String CAFE = "0f000000-0000-4000-8000-000000000001";
    private static final String REQUESTS = "0f000000-0000-4000-8000-000000000002";
    private static final String JISU = "a1000000-0000-4000-8000-000000000001";
    private static final String MINJI = "a1000000-0000-4000-8000-000000000002";
    private static final String SEOYEON = "a1000000-0000-4000-8000-000000000003";
    private static final String JUNHO = "a1000000-0000-4000-8000-000000000004";
    private static final String OUTSIDER = "a1000000-0000-4000-8000-000000000007";

    private static JdbcTemplate jdbc;
    private static long before;

    @BeforeAll
    static void migrateTheWorld() throws SQLException {
        try (Connection connection = connect();
                Statement statement = connection.createStatement()) {
            statement.execute("CREATE EXTENSION IF NOT EXISTS vector SCHEMA public");
        }
        migrate(MigrationVersion.fromVersion(ProdShapeWorld.SCHEMA_VERSION));
        try (Connection connection = connect()) {
            ProdShapeWorld.load(connection, ProdShapeWorld.today());
        }
        migrate(MigrationVersion.fromVersion("20261104.2125"));
        jdbc = new JdbcTemplate(
                new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
        // 옛 모양 — 근무 규칙에서 복사해 온 짝(회원 번호). 차례에 틈이 있다(앞의 짝이 탈퇴 파기로 빈 칸이 된 모양 포함).
        jdbc.update(
                """
                INSERT INTO roster_pairs (roster_id, sort_order, kind, first_user_id, second_user_id, from_date, to_date, hard) VALUES
                    (?::uuid, 0, 'TOGETHER', ?::uuid, ?::uuid, NULL, NULL, TRUE),
                    (?::uuid, 1, 'APART', ?::uuid, ?::uuid, NULL, NULL, TRUE),
                    (?::uuid, 2, 'APART', ?::uuid, NULL, NULL, NULL, TRUE),
                    (?::uuid, 4, 'TOGETHER', ?::uuid, ?::uuid, '2026-12-01', '2026-12-07', FALSE),
                    (?::uuid, 0, 'APART', ?::uuid, ?::uuid, NULL, NULL, TRUE),
                    (?::uuid, 3, 'TOGETHER', ?::uuid, ?::uuid, NULL, NULL, TRUE)
                """,
                CAFE,
                JISU,
                MINJI,
                CAFE,
                MINJI,
                OUTSIDER,
                CAFE,
                SEOYEON,
                CAFE,
                MINJI,
                JUNHO,
                REQUESTS,
                JUNHO,
                JISU,
                REQUESTS,
                SEOYEON,
                JISU);
        before = jdbc.queryForObject("SELECT COUNT(*) FROM roster_pairs", Long.class);
        migrate(MigrationVersion.LATEST);
    }

    @Test
    void movesPairsBetweenRosterMembersToMemberIdsAndRenumbersThem() {
        List<Map<String, Object>> pairs = jdbc.queryForList(
                """
                SELECT roster_id::text AS roster, sort_order, kind, first_member_id::text AS first,
                       second_member_id::text AS second, from_date::text AS from_date, hard
                  FROM roster_pairs ORDER BY roster_id, sort_order
                """);

        assertThat(pairs)
                .containsExactly(
                        pair(CAFE, 0, "TOGETHER", JISU, MINJI, null, true),
                        pair(CAFE, 1, "TOGETHER", MINJI, JUNHO, "2026-12-01", false),
                        pair(REQUESTS, 0, "TOGETHER", SEOYEON, JISU, null, true));
        assertThat(before - pairs.size())
                .as("근무 멤버가 아닌 사람(바깥·준호는 신청 근무표의 멤버가 아니다)·빈 칸이 든 짝")
                .isEqualTo(3);
    }

    @Test
    void deletingARosterMemberDeletesTheirPairsAndOutsidersCannotBePaired() throws SQLException {
        try (Connection connection = connect()) {
            connection.setAutoCommit(false);
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("DELETE FROM roster_members WHERE roster_id = '" + REQUESTS
                        + "' AND member_id = '" + SEOYEON + "'");
                try (java.sql.ResultSet rows = statement.executeQuery(
                        "SELECT COUNT(*) FROM roster_pairs WHERE roster_id = '" + REQUESTS + "'")) {
                    rows.next();
                    assertThat(rows.getLong(1)).isZero();
                }
            } finally {
                connection.rollback();
            }
        }

        assertThatThrownBy(() -> jdbc.update(
                        """
                        INSERT INTO roster_pairs (roster_id, sort_order, kind, first_member_id, second_member_id, hard)
                        VALUES (?::uuid, 9, 'APART', ?::uuid, ?::uuid, TRUE)
                        """,
                        CAFE,
                        JISU,
                        OUTSIDER))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void leavesEveryInvariantAtZeroRows() {
        List<String> broken = new ArrayList<>();
        for (ProdShapeChecks.Check check : ProdShapeChecks.all()) {
            Long rows = jdbc.queryForObject(check.countSql(), Long.class);
            if (rows != null && rows > 0) {
                broken.add(check.name() + " → " + rows);
            }
        }
        assertThat(broken).isEmpty();
    }

    private static Map<String, Object> pair(
            String roster, int order, String kind, String first, String second, String from, boolean hard) {
        Map<String, Object> row = new java.util.LinkedHashMap<>();
        row.put("roster", roster);
        row.put("sort_order", order);
        row.put("kind", kind);
        row.put("first", first);
        row.put("second", second);
        row.put("from_date", from);
        row.put("hard", hard);
        return row;
    }

    private static void migrate(MigrationVersion target) {
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations(MigrationLocations.all())
                .target(target)
                .load()
                .migrate();
    }

    private static Connection connect() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }
}
