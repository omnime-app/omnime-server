package com.jaeychoi.omnime.infrastructure.persistence;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.atomic.AtomicInteger;

import org.flywaydb.core.Flyway;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * 시험 JVM 하나에 Postgres 한 대. 시험 클래스는 이 서버 안에 <b>자기 데이터베이스</b>를 받는다
 * ({@link MigratedPostgres}, {@link BlankPostgres}).
 *
 * <p>예전에는 클래스마다 컨테이너를 새로 띄우고 마이그레이션을 처음부터 돌렸다. 영속성 시험 시간의 3분의 1이
 * 그 기다림이었다. 격리의 단위는 컨테이너가 아니라 데이터베이스여도 충분하다 — 다른 데이터베이스의 행은
 * 어떤 질의로도 보이지 않는다.
 *
 * <p><b>마이그레이션은 한 번만 돌린다.</b> 다 올린 스키마를 템플릿 데이터베이스에 만들어 두고, 클래스마다
 * {@code CREATE DATABASE … TEMPLATE}으로 복제한다. Postgres가 파일을 통째로 베끼는 것이라 마이그레이션을
 * 다시 도는 것보다 훨씬 싸고, 마이그레이션이 심어 둔 기본 행(공휴일 규칙·정책)도 그대로 따라온다.
 *
 * <p>멈추지 않는다. 뒷정리는 Testcontainers의 Ryuk이 JVM이 끝날 때 한다.
 */
final class PostgresServer {

    private static final String TEMPLATE = "omnime_template";

    /**
     * 연결 상한을 기본(100)보다 넉넉히 둔다. 클래스마다 컨텍스트가 뜨고 컨텍스트마다 커넥션 풀이 있는데,
     * 예전에는 그 풀들이 각자 다른 서버에 붙었다. 이제 한 서버에 모인다. {@code fsync=off}는
     * {@code PostgreSQLContainer}의 기본값인데 명령을 바꾸면 사라지므로 다시 적는다.
     */
    private static final PostgreSQLContainer<?> SERVER = new PostgreSQLContainer<>(PostgresImage.NAME)
            .withCommand("postgres", "-c", "fsync=off", "-c", "max_connections=400");

    private static final AtomicInteger SEQUENCE = new AtomicInteger();
    private static boolean templateReady;

    /** 다 올린 스키마를 복제한 새 데이터베이스의 이름. */
    static synchronized String createMigrated() {
        start();
        if (!templateReady) {
            execute("CREATE DATABASE " + TEMPLATE);
            Flyway.configure()
                    .dataSource(urlOf(TEMPLATE), username(), password())
                    .locations(MigrationLocations.all())
                    .load()
                    .migrate();
            templateReady = true;
        }
        return create("TEMPLATE " + TEMPLATE);
    }

    /** 아무것도 없는 새 데이터베이스의 이름. 마이그레이션을 스스로 한 단계씩 돌려 보는 시험이 쓴다. */
    static synchronized String createBlank() {
        start();
        return create("TEMPLATE template0");
    }

    /**
     * 클래스가 끝나면 그 데이터베이스를 지운다. 그 클래스의 스프링 컨텍스트가 캐시에 남아 연결을 쥐고 있을 수
     * 있어 {@code FORCE}로 끊는다 — 데이터베이스 이름이 클래스마다 달라 그 컨텍스트가 다시 쓰일 일은 없다.
     */
    static synchronized void drop(String database) {
        execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
    }

    static String urlOf(String database) {
        return "jdbc:postgresql://" + SERVER.getHost() + ":" + SERVER.getMappedPort(PostgreSQLContainer.POSTGRESQL_PORT)
                + "/" + database;
    }

    static String username() {
        return SERVER.getUsername();
    }

    static String password() {
        return SERVER.getPassword();
    }

    private static String create(String source) {
        String database = "t" + SEQUENCE.incrementAndGet();
        execute("CREATE DATABASE " + database + " " + source);
        return database;
    }

    private static void start() {
        if (!SERVER.isRunning()) {
            SERVER.start();
        }
    }

    /** 서버의 기본 데이터베이스에 붙어 실행한다. 템플릿에 붙어 있으면 그 템플릿으로 복제할 수 없다. */
    private static void execute(String sql) {
        try (Connection connection = DriverManager.getConnection(SERVER.getJdbcUrl(), username(), password());
                Statement statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException e) {
            throw new IllegalStateException(sql, e);
        }
    }

    private PostgresServer() {}
}
