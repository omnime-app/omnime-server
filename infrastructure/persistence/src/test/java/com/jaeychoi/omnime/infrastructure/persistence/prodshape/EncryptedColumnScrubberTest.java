package com.jaeychoi.omnime.infrastructure.persistence.prodshape;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.infrastructure.persistence.BlankPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.EncryptedColumnScrubber;
import com.jaeychoi.omnime.infrastructure.persistence.ProdShapeChecks;
import com.jaeychoi.omnime.infrastructure.persistence.ProdShapeWorld;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/**
 * 운영 사본 연습 ③(설계 14절 L6) — 사본의 사람에 대한 값을 가짜로 바꾸는 도구. 고정 데이터를 운영 사본 삼아(L1과 같은 길로 끝까지 올린 스키마) 돌린다.
 *
 * <ul>
 *   <li>끝까지 올린 스키마의 글 칸이 모두 분류돼 있다(모르는 칸 0) — 재설계 PR이 칸을 더하면 여기서 먼저 깨진다
 *   <li>바꾼 뒤 원래 개인정보가 하나도 남지 않고, 잠근 칸은 시험 열쇠로 풀리고, 여러 표에 같이 있는 값은 같은 가짜 값이다
 *   <li>바꾼 뒤에도 점검 조회문이 모두 0줄이다(제약은 커밋이 통과한 것으로 본다)
 *   <li>모르는 칸·표식 없는 DB·남는 표를 바꾸는 지우기·로컬이 아닌 주소에서는 아무것도 바꾸지 않고 멈춘다
 * </ul>
 */
@Testcontainers
class EncryptedColumnScrubberTest {

    @Container
    private static final BlankPostgres POSTGRES = new BlankPostgres();

    /** 가짜 값으로 덮는 평문 칸 가운데 고정 데이터에 값이 있는 것. 바꾼 뒤 원래 값이 하나도 남지 않아야 한다. */
    private static final List<String> PLAIN = List.of(
            "users.nickname",
            "integration_connections.email",
            "integration_connections.external_account_id",
            "integration_connections.account_label",
            "calendar_connections.account_label",
            "calendar_connection_calendars.name",
            "calendar_connection_calendars.external_calendar_id",
            "calendar_event_links.external_event_id",
            "integration_rooms.name",
            "integration_rooms.external_room_id",
            "interpretations.source_room_id",
            "interpretations.source_room_name",
            "schedules.source_room_id",
            "schedules.source_channel_name",
            "schedules.source_external_message_id",
            "schedules.shift_name",
            "schedule_categories.name",
            "category_shift_types.name");

    private final DataCipher cipher = ProdShapeWorld.testCipher();

    @BeforeAll
    static void theWorldAsAProdCopy() throws SQLException {
        ProdShapeWorld.loadAtBaselineThenMigrate(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword(), ProdShapeWorld.today());
        try (Connection connection = connect();
                Statement statement = connection.createStatement()) {
            // 지우는 표에도 줄이 있게 — 고정 데이터에는 로그인 계정·푸시 토큰이 없다.
            statement.execute(
                    "INSERT INTO social_identities (id, user_id, provider, subject, email)"
                            + " VALUES (gen_random_uuid(), 'a1000000-0000-4000-8000-000000000001', 'KAKAO', 'kakao-123', 'fx-jisoo@example.com')");
            statement.execute(
                    "INSERT INTO push_device_tokens (id, user_id, provider, platform, environment, token)"
                            + " VALUES (gen_random_uuid(), 'a1000000-0000-4000-8000-000000000001', 'APNS', 'IOS', 'PRODUCTION', 'fx-apns-token')");
            EncryptedColumnScrubber.markAsRehearsalCopy(connection);
        }
    }

    @Test
    void everyTextualColumnOfTheLatestSchemaIsClassified() throws SQLException {
        try (Connection connection = connect()) {
            assertThat(EncryptedColumnScrubber.unclassified(connection))
                    .as("분류 안 된 칸")
                    .isEmpty();
            Map<String, Integer> counts = EncryptedColumnScrubber.classificationCounts(connection);
            System.out.println("scrub classification: " + counts);
            assertThat(counts).doesNotContainKey("unclassified");
        }
    }

    @Test
    void personalValuesEndUpFakeWithRelationsKeptAndChecksStillClean() throws SQLException {
        try (Connection connection = connect()) {
            Map<String, List<String>> plainBefore = plainValues(connection);
            List<String> titlesBefore = openAll(connection, "schedules", "title_enc");
            String shiftNamesMatchingTheirType = single(connection, SHIFT_NAME_MATCHES);
            assertThat(plainBefore.get("users.nickname")).contains("지수", "민지");
            assertThat(plainBefore.get("integration_rooms.name")).contains("카페팀 공지");
            assertThat(plainBefore)
                    .allSatisfy(
                            (column, values) -> assertThat(values).as(column).isNotEmpty());

            Map<String, Long> changed = EncryptedColumnScrubber.scrub(connection, cipher);

            // 잠근 칸: 원래 글이 없고 시험 열쇠로 풀린다.
            assertThat(titlesBefore).contains("치과", "카페팀 회식");
            List<String> titlesAfter = openAll(connection, "schedules", "title_enc");
            assertThat(titlesAfter).hasSameSizeAs(titlesBefore).noneMatch(titlesBefore::contains);
            assertThat(openAll(connection, "teams", "name_enc")).noneMatch(name -> name.contains("카페"));
            assertThat(openAll(connection, "schedule_edit_history", "changes_enc"))
                    .containsOnly("[]");
            assertThat(openAll(connection, "team_invites", "code_enc")).allMatch(code -> code.startsWith("scrubbed-"));
            // 평문 칸: 원래 값이 하나도 남지 않는다(칸마다, 줄 수는 그대로).
            Map<String, List<String>> plainAfter = plainValues(connection);
            List<String> leaked = new ArrayList<>();
            plainBefore.forEach((column, values) -> {
                List<String> after = plainAfter.get(column);
                if (after.size() != values.size()) {
                    leaked.add(column + " rows " + values.size() + " → " + after.size());
                }
                values.stream().filter(after::contains).forEach(value -> leaked.add(column + " = " + value));
            });
            assertThat(leaked).as("가짜 값으로 바뀌지 않은 평문").isEmpty();
            assertThat(plainAfter.get("users.nickname")).allMatch(name -> name.startsWith("회원 "));
            assertThat(
                            single(
                                    connection,
                                    "SELECT COUNT(*) FROM interpretations WHERE request IS NOT NULL OR target_snapshots IS NOT NULL"))
                    .isEqualTo("0");
            assertThat(single(
                            connection,
                            "SELECT rules -> 'shifts' -> 0 ->> 'name' || '/' || (rules -> 'shifts' -> 0 ->> 'id')"
                                    + " FROM rosters WHERE id = '0f000000-0000-4000-8000-000000000001'"))
                    .as("근무 이름만 바뀌고 id는 그대로")
                    .isEqualTo("근무 1/open");
            // 같은 원래 값 → 같은 가짜 값: 방 id·방 이름이 방 표·해석·일정에서 같고, 근무 이름은 시간대와 그 복사가 같다.
            String room = single(connection, "SELECT external_room_id FROM integration_rooms");
            assertThat(room).startsWith("room-");
            assertThat(
                            single(
                                    connection,
                                    "SELECT source_room_id FROM interpretations WHERE id = '1a000000-0000-4000-8000-000000000002'"))
                    .isEqualTo(room);
            assertThat(single(
                            connection,
                            "SELECT source_room_id FROM schedules WHERE id = '5c000000-0000-4000-8000-000000000403'"))
                    .isEqualTo(room);
            String roomName = single(connection, "SELECT name FROM integration_rooms");
            assertThat(roomName).startsWith("방 ");
            assertThat(
                            single(
                                    connection,
                                    "SELECT source_channel_name FROM schedules WHERE id = '5c000000-0000-4000-8000-000000000403'"))
                    .isEqualTo(roomName);
            assertThat(
                            single(
                                    connection,
                                    "SELECT source_room_name FROM interpretations WHERE id = '1a000000-0000-4000-8000-000000000002'"))
                    .isEqualTo(roomName);
            assertThat(single(connection, SHIFT_NAME_MATCHES))
                    .isEqualTo(shiftNamesMatchingTheirType)
                    .isNotEqualTo("0");
            // 줄째 지운 표.
            for (String table :
                    List.of("social_identities", "push_device_tokens", "ai_conversation_messages", "inquiries")) {
                assertThat(single(connection, "SELECT COUNT(*) FROM " + table))
                        .as(table)
                        .isEqualTo("0");
            }
            assertThat(changed)
                    .containsKey("schedules.title_enc")
                    .containsKey("users.nickname")
                    .containsEntry("social_identities (rows deleted)", 1L)
                    .containsEntry("push_device_tokens (rows deleted)", 1L);
            // 바꾼 뒤에도 점검이 모두 0줄.
            List<String> broken = new ArrayList<>();
            for (ProdShapeChecks.Check check : ProdShapeChecks.all()) {
                String rows = single(connection, check.countSql());
                if (!rows.equals("0")) {
                    broken.add(check.name() + " → " + rows);
                }
            }
            assertThat(ProdShapeChecks.all()).hasSizeGreaterThanOrEqualTo(17);
            assertThat(broken).as("가짜 값으로 바꾼 뒤 어긴 점검").isEmpty();
        }
    }

    @Test
    void anUnclassifiedColumnStopsEverything() throws SQLException {
        try (Connection connection = connect();
                Statement statement = connection.createStatement()) {
            String nicknames = single(connection, "SELECT string_agg(nickname, ',' ORDER BY id) FROM users");
            statement.execute("CREATE TABLE scrub_probe (id INT PRIMARY KEY, note TEXT)");
            statement.execute("INSERT INTO scrub_probe VALUES (1, '진짜 글')");
            try {
                assertThatThrownBy(() -> EncryptedColumnScrubber.scrub(connection, cipher))
                        .hasMessageContaining("scrub_probe.note");
                assertThat(single(connection, "SELECT string_agg(nickname, ',' ORDER BY id) FROM users"))
                        .as("아무것도 바꾸지 않았다")
                        .isEqualTo(nicknames);
            } finally {
                statement.execute("DROP TABLE scrub_probe");
            }
        }
    }

    @Test
    void aDropThatWouldChangeAKeptTableStopsEverything() throws SQLException {
        try (Connection connection = connect();
                Statement statement = connection.createStatement()) {
            statement.execute(
                    "CREATE TABLE scrub_probe_fk (id INT PRIMARY KEY, inquiry_id UUID REFERENCES inquiries(id) ON DELETE CASCADE)");
            try {
                assertThatThrownBy(() -> EncryptedColumnScrubber.scrub(connection, cipher))
                        .hasMessageContaining("scrub_probe_fk");
            } finally {
                statement.execute("DROP TABLE scrub_probe_fk");
            }
        }
    }

    @Test
    void refusesADatabaseWithoutTheRehearsalMarker() throws SQLException {
        try (Connection connection = connect();
                Statement statement = connection.createStatement()) {
            statement.execute(
                    "DO $$ BEGIN EXECUTE format('COMMENT ON DATABASE %I IS NULL', current_database()); END $$");
            try {
                assertThatThrownBy(() -> EncryptedColumnScrubber.scrub(connection, cipher))
                        .hasMessageContaining("rehearsal marker");
            } finally {
                EncryptedColumnScrubber.markAsRehearsalCopy(connection);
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

    /** 개인 근무 가운데 shift_name이 제 시간대 이름과 같은 줄 수 — 같은 가짜 값으로 바뀌면 바꾼 뒤에도 같다. */
    private static final String SHIFT_NAME_MATCHES =
            "SELECT COUNT(*) FROM schedules s JOIN category_shift_types t ON t.id = s.shift_type_id WHERE s.shift_name = t.name";

    private static Map<String, List<String>> plainValues(Connection connection) throws SQLException {
        Map<String, List<String>> values = new HashMap<>();
        for (String key : PLAIN) {
            String table = key.substring(0, key.indexOf('.'));
            String column = key.substring(key.indexOf('.') + 1);
            List<String> list = new ArrayList<>();
            try (Statement statement = connection.createStatement();
                    ResultSet rows = statement.executeQuery(
                            "SELECT " + column + " FROM " + table + " WHERE " + column + " IS NOT NULL")) {
                while (rows.next()) {
                    list.add(rows.getString(1));
                }
            }
            values.put(key, list);
        }
        return values;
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

    private static String single(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery(sql)) {
            rows.next();
            return rows.getString(1);
        }
    }

    private static Connection connect() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }
}
