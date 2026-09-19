package com.jaeychoi.omnime.infrastructure.persistence;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.lifecycle.Startable;

/**
 * 경계 테스트가 쓰는, 마이그레이션을 다 올린 Postgres 데이터베이스 하나. 접속 정보를 함께 들고 있어서
 * 테스트는 자기가 확인하려는 것만 적으면 된다. 마이그레이션 위치와 {@code ddl-auto}가 여기 있는 이유도 같다 —
 * 스키마를 어떻게 세우는지는 개별 테스트의 관심사가 아니라 이 데이터베이스의 성질이다.
 *
 * <p><b>테스트 클래스마다 자기 데이터베이스를 받는다.</b> 한 데이터베이스를 여러 클래스가 나눠 쓰면
 * {@code @Transactional(NOT_SUPPORTED)}로 도는 테스트들이 커밋한 행이 서로에게 새어 든다 — 사용자를
 * 가리지 않고 "전부"를 보는 스윕 질의가 바로 그것에 걸린다. 서버는 JVM 안에서 나눠 쓰지만
 * ({@link PostgresServer}) 데이터베이스는 나눠 쓰지 않는다.
 *
 * <p>{@code @Container}로 걸어 두면 클래스가 시작할 때 만들고 끝날 때 지운다.
 */
public final class MigratedPostgres implements Startable {

    private String database;

    @Override
    public void start() {
        if (database == null) {
            database = PostgresServer.createMigrated();
        }
    }

    @Override
    public void stop() {
        if (database != null) {
            PostgresServer.drop(database);
            database = null;
        }
    }

    public String getJdbcUrl() {
        return PostgresServer.urlOf(database);
    }

    public String getUsername() {
        return PostgresServer.username();
    }

    public String getPassword() {
        return PostgresServer.password();
    }

    /**
     * 이 데이터베이스를 가리키도록 데이터 원본과 마이그레이션 설정을 등록한다. 스키마는 이미 올라 있어
     * Flyway는 이력을 확인만 한다 — 그래도 켜 두는 이유는 운영과 같은 길로 컨텍스트가 뜨게 하려는 것이다.
     */
    public void describeTo(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", this::getJdbcUrl);
        registry.add("spring.datasource.username", this::getUsername);
        registry.add("spring.datasource.password", this::getPassword);
        registry.add("spring.flyway.enabled", () -> true);
        registry.add("spring.flyway.locations", MigrationLocations::property);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }
}
