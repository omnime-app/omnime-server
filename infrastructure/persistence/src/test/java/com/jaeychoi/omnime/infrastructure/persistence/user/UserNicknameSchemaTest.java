package com.jaeychoi.omnime.infrastructure.persistence.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.PostgresImage;

/**
 * 닉네임 유일성은 애플리케이션이 아니라 DB가 보증한다. 애플리케이션 검사만 있으면 동시에 들어온 두
 * 가입이 둘 다 "비어 있다"를 보고 둘 다 저장된다. 인덱스가 실제로 무엇을 같은 이름으로 보는지는
 * Postgres에서만 확인할 수 있다.
 *
 * <p>테스트마다 자기 스키마에서 마이그레이션을 돌리므로 서로 간섭하지 않는다.
 */
@Testcontainers
class UserNicknameSchemaTest {

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(PostgresImage.NAME);

    /**
     * 확장은 스키마가 아니라 데이터베이스에 하나뿐이다. 마이그레이션의
     * {@code CREATE EXTENSION IF NOT EXISTS}가 먼저 돌면 그 확장이 첫 테스트의 스키마에 들어가고, 그
     * 뒤의 스키마에서는 아무 일도 하지 않아 {@code vector} 타입이 보이지 않는다. 모든 스키마가 볼 수
     * 있도록 {@code public}에 미리 만들어 둔다.
     */
    @BeforeAll
    static void installTheVectorExtensionWhereEverySchemaCanSeeIt() throws SQLException {
        try (Connection connection = DriverManager.getConnection(
                        POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
                Statement statement = connection.createStatement()) {
            statement.execute("CREATE EXTENSION IF NOT EXISTS vector SCHEMA public");
        }
    }

    @Test
    void rejectsTwoUsersWithTheSameNickname() throws SQLException {
        try (Connection connection = migrated("nickname_duplicate")) {
            insertUser(connection, "재영");

            assertThatThrownBy(() -> insertUser(connection, "재영")).hasMessageContaining("ux_users_nickname");
        }
    }

    @Test
    void rejectsNicknamesThatDifferOnlyInCase() throws SQLException {
        try (Connection connection = migrated("nickname_case")) {
            insertUser(connection, "Jaeyong");

            assertThatThrownBy(() -> insertUser(connection, "jaeYONG")).hasMessageContaining("ux_users_nickname");
        }
    }

    /** 조합형으로 인코딩된 한글은 바이트가 다르지만 화면에서는 같은 글자다. */
    @Test
    void rejectsNicknamesThatDifferOnlyInUnicodeNormalization() throws SQLException {
        String decomposed = Normalizer.normalize("재영", Normalizer.Form.NFD);

        try (Connection connection = migrated("nickname_unicode")) {
            insertUser(connection, "재영");

            assertThat(decomposed).isNotEqualTo("재영");
            assertThatThrownBy(() -> insertUser(connection, decomposed)).hasMessageContaining("ux_users_nickname");
        }
    }

    @Test
    void allowsDifferentNicknames() throws SQLException {
        try (Connection connection = migrated("nickname_distinct")) {
            insertUser(connection, "재영");
            insertUser(connection, "재영2");

            assertThat(count(connection)).isEqualTo(2);
        }
    }

    /** 이미 있던 행도 애플리케이션과 같은 형태로 옮겨 둬야 인덱스와 저장 값이 어긋나지 않는다. */
    @Test
    void normalisesNicknamesThatWereStoredBeforeTheIndexExisted() throws SQLException {
        String schema = "nickname_backfill";
        migrate(schema, MigrationVersion.fromVersion("19"));

        try (Connection connection = connect(schema)) {
            insertUser(connection, "  김   재영  ");
        }

        migrate(schema, MigrationVersion.LATEST);

        try (Connection connection = connect(schema)) {
            assertThat(nicknames(connection)).containsExactly("김 재영");
        }
    }

    private static Connection migrated(String schema) throws SQLException {
        migrate(schema, MigrationVersion.LATEST);
        return connect(schema);
    }

    /** {@code public}을 함께 넘겨 검색 경로에 남긴다. {@code vector} 타입이 거기에만 있다. */
    private static void migrate(String schema, MigrationVersion target) {
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .schemas(schema, "public")
                .locations(MigrationLocations.all())
                .target(target)
                .load()
                .migrate();
    }

    private static Connection connect(String schema) throws SQLException {
        Connection connection =
                DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        try (Statement statement = connection.createStatement()) {
            statement.execute("SET search_path TO " + schema);
        }
        return connection;
    }

    private static void insertUser(Connection connection, String nickname) throws SQLException {
        try (PreparedStatement statement =
                connection.prepareStatement("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, ?)")) {
            statement.setObject(1, UUID.randomUUID());
            statement.setString(2, nickname);
            statement.setString(3, "Asia/Seoul");
            statement.executeUpdate();
        }
    }

    private static int count(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery("SELECT count(*) FROM users")) {
            rows.next();
            return rows.getInt(1);
        }
    }

    private static List<String> nicknames(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery("SELECT nickname FROM users ORDER BY nickname")) {
            List<String> found = new ArrayList<>();
            while (rows.next()) {
                found.add(rows.getString(1));
            }
            return found;
        }
    }
}
