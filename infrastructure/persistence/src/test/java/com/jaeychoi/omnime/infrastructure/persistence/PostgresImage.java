package com.jaeychoi.omnime.infrastructure.persistence;

/**
 * 테스트가 띄우는 Postgres 이미지. {@code docker-compose.yml}과 같은 것이어야 한다 — 마이그레이션이
 * {@code CREATE EXTENSION vector}를 하므로 확장이 없는 공식 이미지로는 스키마가 서지 않고, 그러면
 * 관심사와 상관없이 모든 영속성 테스트가 함께 깨진다.
 *
 * <p>{@link MigrationLocations}와 같은 이유로 한 곳에 모아 둔다. 이미지를 올릴 때 고칠 자리가 하나여야
 * 개발 환경과 테스트가 서로 다른 Postgres를 보는 일이 생기지 않는다.
 */
public final class PostgresImage {

    /** pgvector/pgvector는 공식 postgres 이미지 위에 확장만 얹은 것이라 동작이 같다. */
    public static final String NAME = "pgvector/pgvector:pg17";

    private PostgresImage() {}
}
