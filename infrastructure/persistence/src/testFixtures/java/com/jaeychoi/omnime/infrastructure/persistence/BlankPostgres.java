package com.jaeychoi.omnime.infrastructure.persistence;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.lifecycle.Startable;

/**
 * 아무것도 없는 Postgres 데이터베이스 하나. 마이그레이션을 특정 버전까지만 올려 두고 옛 모양의 행을 넣은 뒤
 * 나머지를 올려 보는 스키마 시험이 쓴다 — {@link MigratedPostgres}는 이미 끝까지 올라 있어 그 과정을 볼 수 없다.
 */
public final class BlankPostgres implements Startable {

    private String database;

    @Override
    public void start() {
        if (database == null) {
            database = PostgresServer.createBlank();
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
     * 이 데이터베이스를 가리키도록 데이터 원본과 마이그레이션 설정을 등록한다({@link MigratedPostgres#describeTo}와 같다). 스프링을 띄우기 전에
     * 스키마를 끝까지 올려 두어야 한다 — 그러면 Flyway는 이력을 확인만 한다.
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
