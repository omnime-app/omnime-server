package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.OffsetDateTime;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.infrastructure.persistence.BlankPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;

/**
 * 잡의 글·사진·메모 칸을 말 표로 옮기는 마이그레이션(V20260928_1300). 옛 잡은 전부 말 하나가 되고 — 차례 0, 보낸 때는 잡이
 * 만들어진 때 — 잠긴 칸은 <b>바이트 그대로</b> 옮겨진다. 봉투가 칸을 가리지 않으므로 옮긴 암호문이 새 칸에서 그대로 풀린다.
 */
@Testcontainers
class InterpretationJobMessagesMigrationTest {

    @Container
    private static final BlankPostgres POSTGRES = new BlankPostgres();

    @BeforeAll
    static void installTheVectorExtensionWhereEverySchemaCanSeeIt() throws SQLException {
        try (Connection connection = DriverManager.getConnection(
                        POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
                Statement statement = connection.createStatement()) {
            statement.execute("CREATE EXTENSION IF NOT EXISTS vector SCHEMA public");
        }
    }

    @Test
    void movesEveryExistingJobIntoOneMessageAndDropsTheOldColumns() throws SQLException {
        String schema = "job_messages_migration";
        migrate(schema, MigrationVersion.fromVersion("20260928.1112"));
        byte[] sealedText = {1, 7, 7, 7};
        byte[] sealedMemos = {1, 9, 9};
        OffsetDateTime createdAt = OffsetDateTime.parse("2026-09-20T04:05:06.123456Z");
        UUID withEverything = UUID.randomUUID();
        UUID textOnly = UUID.randomUUID();
        UUID userId;
        try (Connection connection = connect(schema)) {
            userId = insertUser(connection);
            insertJob(
                    connection,
                    withEverything,
                    userId,
                    sealedText,
                    "[\"me/a.png\",\"me/b.jpg\"]",
                    sealedMemos,
                    createdAt);
            insertJob(connection, textOnly, userId, sealedText, null, null, createdAt.plusSeconds(1));
        }

        migrate(schema, MigrationVersion.LATEST);

        try (Connection connection = connect(schema);
                PreparedStatement statement = connection.prepareStatement(
                        """
                        SELECT user_id, seq, text_enc, object_keys, memos_enc, sent_at, client_message_id
                          FROM interpretation_job_messages WHERE job_id = ?
                        """)) {
            statement.setObject(1, withEverything);
            try (ResultSet rows = statement.executeQuery()) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getObject("user_id", UUID.class)).isEqualTo(userId);
                assertThat(rows.getInt("seq")).isZero();
                assertThat(rows.getBytes("text_enc")).as("잠긴 글은 바이트 그대로").isEqualTo(sealedText);
                assertThat(rows.getString("object_keys")).isEqualTo("[\"me/a.png\",\"me/b.jpg\"]");
                assertThat(rows.getBytes("memos_enc")).isEqualTo(sealedMemos);
                assertThat(rows.getObject("sent_at", OffsetDateTime.class).toInstant())
                        .as("보낸 때는 잡이 만들어진 때")
                        .isEqualTo(createdAt.toInstant());
                assertThat(rows.getObject("client_message_id")).isNull();
                assertThat(rows.next()).as("옛 잡은 말 하나").isFalse();
            }
            statement.setObject(1, textOnly);
            try (ResultSet rows = statement.executeQuery()) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getString("object_keys")).isNull();
                assertThat(rows.getBytes("memos_enc")).isNull();
            }
            assertThat(columnsLeft(connection, schema)).as("옛 칸은 지워진다").isZero();
        }
    }

    private static int columnsLeft(Connection connection, String schema) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                """
                SELECT count(*) FROM information_schema.columns
                 WHERE table_schema = ? AND table_name = 'interpretation_jobs'
                   AND column_name IN ('input_text_enc', 'input_object_keys', 'input_memos_enc')
                """)) {
            statement.setString(1, schema);
            try (ResultSet rows = statement.executeQuery()) {
                rows.next();
                return rows.getInt(1);
            }
        }
    }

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

    private static UUID insertUser(Connection connection) throws SQLException {
        UUID userId = UUID.randomUUID();
        try (PreparedStatement statement =
                connection.prepareStatement("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')")) {
            statement.setObject(1, userId);
            statement.setString(2, "재영-" + userId);
            statement.executeUpdate();
        }
        return userId;
    }

    private static void insertJob(
            Connection connection,
            UUID jobId,
            UUID userId,
            byte[] textEnc,
            String objectKeys,
            byte[] memosEnc,
            OffsetDateTime createdAt)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                """
                INSERT INTO interpretation_jobs
                    (id, user_id, input_source, input_text_enc, input_object_keys, input_memos_enc, status, created_at)
                VALUES (?, ?, 'text', ?, ?, ?, 'DONE', ?)
                """)) {
            statement.setObject(1, jobId);
            statement.setObject(2, userId);
            statement.setBytes(3, textEnc);
            statement.setString(4, objectKeys);
            statement.setBytes(5, memosEnc);
            statement.setObject(6, createdAt);
            statement.executeUpdate();
        }
    }
}
