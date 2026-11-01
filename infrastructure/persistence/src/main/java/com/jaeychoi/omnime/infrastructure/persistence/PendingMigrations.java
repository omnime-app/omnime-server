package com.jaeychoi.omnime.infrastructure.persistence;

import java.util.Arrays;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.output.MigrateResult;
import org.flywaydb.core.internal.info.MigrationInfoImpl;

/**
 * 이미 쓰고 있는 DB에 밀린 마이그레이션을 <b>한 트랜잭션으로</b> 올린다. 하나라도 멈추면 아무것도 바뀌지 않는다.
 *
 * <p>Flyway의 기본은 파일마다 커밋이다. 한 배포에 여러 파일이 함께 나가면(예: 모임·근무표·일정 재설계의 다섯 파일) 가운데 파일이 멈출 때 앞 파일만
 * 커밋된 DB가 남고, 옛 서버도 새 서버도 그 DB로 뜨지 못한다. 묶으면 멈춘 배포가 곧 배포 전 DB다 — Postgres는 DDL도 트랜잭션 안이다.
 *
 * <p>묶지 않는 때 둘:
 *
 * <ul>
 *   <li>처음 세우는 DB(시험·로컬) — 지킬 데이터가 없고, 옛 파일 중 트랜잭션 밖에서만 도는 것({@code CREATE INDEX CONCURRENTLY})이 있다.
 *   <li>밀린 파일 중 하나라도 트랜잭션 밖에서만 돈다 — 묶으면 Flyway가 거절한다. 그런 파일은 따로 배포한다.
 * </ul>
 */
public final class PendingMigrations {

    private PendingMigrations() {}

    public static MigrateResult migrate(Flyway flyway) {
        if (!inOneTransaction(flyway)) {
            return flyway.migrate();
        }
        return Flyway.configure()
                .configuration(flyway.getConfiguration())
                .group(true)
                .load()
                .migrate();
    }

    /** 이미 올린 파일이 있고, 밀린 파일이 모두 트랜잭션 안에서 돌 수 있는가. */
    static boolean inOneTransaction(Flyway flyway) {
        var info = flyway.info();
        if (info.applied().length == 0) {
            return false;
        }
        return Arrays.stream(info.pending()).allMatch(PendingMigrations::transactional);
    }

    private static boolean transactional(MigrationInfo migration) {
        // 공개 API에는 이 물음이 없다. Flyway가 묶기 전에 묻는 것과 같은 실행기의 답이다 — 버전을 올려 이 모양이 바뀌면
        // PendingMigrationsTest가 깨진다.
        return ((MigrationInfoImpl) migration)
                .getResolvedMigration()
                .getExecutor()
                .canExecuteInTransaction();
    }
}
