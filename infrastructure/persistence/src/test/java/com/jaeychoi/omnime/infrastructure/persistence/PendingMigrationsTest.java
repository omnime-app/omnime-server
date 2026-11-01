package com.jaeychoi.omnime.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

/** 이미 쓰는 DB의 밀린 마이그레이션은 한 트랜잭션 — 가운데가 멈추면 앞 파일도 남지 않는다. */
class PendingMigrationsTest {

    private static final String DIR = "classpath:db/pending-migrations-test/";

    @Test
    void 처음_세우는_DB는_묶지_않는다() {
        withBlank(db -> assertThat(PendingMigrations.inOneTransaction(flyway(db, "first", "rest")))
                .isFalse());
    }

    @Test
    void 이미_쓰는_DB의_밀린_파일은_하나가_멈추면_모두_되돌린다() {
        withBlank(db -> {
            PendingMigrations.migrate(flyway(db, "first"));
            Flyway rest = flyway(db, "first", "rest");
            assertThat(PendingMigrations.inOneTransaction(rest)).isTrue();

            assertThatThrownBy(() -> PendingMigrations.migrate(rest)).hasMessageContaining("stop guard");

            assertThat(tableExists(db, "pm_first")).isTrue();
            assertThat(tableExists(db, "pm_second")).isFalse();
            assertThat(appliedCount(db)).isEqualTo(1);
        });
    }

    @Test
    void 트랜잭션_밖에서만_도는_파일이_밀려_있으면_묶지_않는다() {
        withBlank(db -> {
            PendingMigrations.migrate(flyway(db, "first"));
            // 판정만 본다 — 쓰던 DB에 CONCURRENTLY를 올리면 Flyway 자신의 잠금 트랜잭션을 기다려 멈춘다(묶음과 상관없는 Flyway 동작).
            assertThat(PendingMigrations.inOneTransaction(flyway(db, "first", "concurrent")))
                    .isFalse();
        });
    }

    private static Flyway flyway(BlankPostgres db, String... dirs) {
        String[] locations = new String[dirs.length];
        for (int i = 0; i < dirs.length; i++) {
            locations[i] = DIR + dirs[i];
        }
        return Flyway.configure()
                .dataSource(db.getJdbcUrl(), db.getUsername(), db.getPassword())
                .locations(locations)
                .load();
    }

    private interface DbTest {
        void run(BlankPostgres db) throws SQLException;
    }

    private static void withBlank(DbTest test) {
        BlankPostgres db = new BlankPostgres();
        db.start();
        try {
            test.run(db);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        } finally {
            db.stop();
        }
    }

    private static boolean tableExists(BlankPostgres db, String table) throws SQLException {
        return queryLong(db, "SELECT COUNT(*) FROM information_schema.tables WHERE table_name = '" + table + "'") > 0;
    }

    private static long appliedCount(BlankPostgres db) throws SQLException {
        return queryLong(db, "SELECT COUNT(*) FROM flyway_schema_history WHERE success AND version IS NOT NULL");
    }

    private static long queryLong(BlankPostgres db, String sql) throws SQLException {
        try (Connection connection = DriverManager.getConnection(db.getJdbcUrl(), db.getUsername(), db.getPassword());
                ResultSet rs = connection.createStatement().executeQuery(sql)) {
            rs.next();
            return rs.getLong(1);
        }
    }
}
