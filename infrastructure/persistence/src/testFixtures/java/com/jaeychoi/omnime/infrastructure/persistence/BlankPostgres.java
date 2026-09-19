package com.jaeychoi.omnime.infrastructure.persistence;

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
}
