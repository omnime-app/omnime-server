package com.jaeychoi.omnime.infrastructure.persistence.prodshape;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.infrastructure.persistence.EncryptedColumnScrubber;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.ProdShapeWorld;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/**
 * 운영 사본 연습 ③(설계 14절 L6) — 잠근 칸을 시험 열쇠의 가짜 값으로 바꾸는 도구. 지금 스키마의 잠근 칸이 모두 규칙을 갖고 있는지, 바꾼 뒤 원래 글이 하나도
 * 남지 않고 시험 열쇠로 풀리는지, 서버가 JSON으로 읽는 칸은 JSON인지, 로컬이 아닌 주소를 거절하는지 본다. 고정 데이터를 운영 사본 삼아 돌린다.
 */
@Testcontainers
class EncryptedColumnScrubberTest {

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    private final DataCipher cipher = ProdShapeWorld.testCipher();

    @Test
    void everyEncryptedColumnEndsUpFakeAndReadableWithTheTestKey() throws SQLException {
        try (Connection connection = connect()) {
            ProdShapeWorld.load(connection, ProdShapeWorld.today());
            List<String> before = openAll(connection, "schedules", "title_enc");

            Map<String, Long> changed = EncryptedColumnScrubber.scrub(connection, cipher);

            assertThat(before).contains("치과", "카페팀 회식");
            List<String> after = openAll(connection, "schedules", "title_enc");
            assertThat(after).hasSameSizeAs(before).noneMatch(before::contains);
            assertThat(openAll(connection, "teams", "name_enc")).noneMatch(name -> name.contains("카페"));
            assertThat(openAll(connection, "schedule_edit_history", "changes_enc"))
                    .containsOnly("[]");
            assertThat(openAll(connection, "team_invites", "code_enc")).allMatch(code -> code.startsWith("scrubbed-"));
            assertThat(count(connection, "SELECT COUNT(*) FROM interpretations WHERE original_message_enc IS NOT NULL"))
                    .isEqualTo(2);
            assertThat(changed)
                    .containsKey("schedules.title_enc")
                    .containsKey("ai_conversation_messages (rows deleted)");
        }
    }

    @Test
    void anEncryptedColumnWithoutARuleStopsEverything() throws SQLException {
        try (Connection connection = connect();
                Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE scrub_probe (id INT PRIMARY KEY, secret_enc BYTEA)");
            statement.execute("INSERT INTO scrub_probe VALUES (1, '\\x00'::bytea)");
            try {
                assertThatThrownBy(() -> EncryptedColumnScrubber.scrub(connection, cipher))
                        .hasMessageContaining("scrub_probe.secret_enc");
            } finally {
                statement.execute("DROP TABLE scrub_probe");
            }
        }
    }

    @Test
    void refusesAnythingButALocalDatabase() {
        assertThatThrownBy(() ->
                        EncryptedColumnScrubber.main(new String[] {"jdbc:postgresql://10.0.0.5:5432/omnime", "x"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("non-local");
    }

    private List<String> openAll(Connection connection, String table, String column) throws SQLException {
        List<String> values = new ArrayList<>();
        try (Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery(
                        "SELECT " + column + " FROM " + table + " WHERE " + column + " IS NOT NULL")) {
            while (rows.next()) {
                values.add(cipher.open(rows.getBytes(1)));
            }
        }
        return values;
    }

    private static long count(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery(sql)) {
            rows.next();
            return rows.getLong(1);
        }
    }

    private static Connection connect() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }
}
