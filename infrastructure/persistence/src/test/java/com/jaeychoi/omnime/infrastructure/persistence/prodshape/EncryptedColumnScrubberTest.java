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
            "schedule_origins.room_id",
            "schedule_origins.channel_name",
            "schedule_origins.external_message_id",
            "schedule_categories.name",
            "shift_types.name",
            "roster_positions.name",
            "roster_positions.short_name");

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
            String tombstoneNames = single(connection, TOMBSTONE_NAMES);
            assertThat(plainBefore.get("users.nickname")).contains("지수", "민지");
            assertThat(plainBefore.get("integration_rooms.name")).contains("카페팀 공지");
            assertThat(plainBefore)
                    .allSatisfy(
                            (column, values) -> assertThat(values).as(column).isNotEmpty());

            // 전역 검사가 헛것이 아니게 — 바꾸기 전에는 원래 글을 여러 표에서 찾는다.
            assertThat(originalsAnywhere(connection))
                    .contains(
                            "users ∋ 지수",
                            "integration_rooms ∋ 카페팀 공지",
                            "roster_positions ∋ 바리스타",
                            "roster_solve_runs ∋ 오픈");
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
                            "SELECT name || '/' || rule_id FROM shift_types"
                                    + " WHERE roster_id = '0f000000-0000-4000-8000-000000000001' AND sort_order = 0"))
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
            assertThat(
                            single(
                                    connection,
                                    "SELECT room_id FROM schedule_origins WHERE schedule_id = '5c000000-0000-4000-8000-000000000403'"))
                    .isEqualTo(room);
            String roomName = single(connection, "SELECT name FROM integration_rooms");
            assertThat(roomName).startsWith("방 ");
            assertThat(single(
                            connection,
                            "SELECT channel_name FROM schedule_origins"
                                    + " WHERE schedule_id = '5c000000-0000-4000-8000-000000000403'"))
                    .isEqualTo(roomName);
            assertThat(
                            single(
                                    connection,
                                    "SELECT source_room_name FROM interpretations WHERE id = '1a000000-0000-4000-8000-000000000002'"))
                    .isEqualTo(roomName);
            assertThat(single(connection, TOMBSTONE_NAMES))
                    .as("시간대를 지운 근무의 복사값으로 만든 시간대 이름도 가짜 값이다")
                    .isNotEqualTo(tombstoneNames);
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
            // PR-B가 지운 칸의 점검 둘(is_open·부모 복사)을 뺐다 — 15개.
            assertThat(ProdShapeChecks.all()).hasSizeGreaterThanOrEqualTo(15);
            assertThat(broken).as("가짜 값으로 바꾼 뒤 어긴 점검").isEmpty();
            // 충돌 요약의 근무 이름은 규칙과 같은 가짜 이름(오픈 = 근무 1, 마감 = 근무 2).
            assertThat(single(
                            connection,
                            "SELECT conflict::text FROM roster_solve_runs"
                                    + " WHERE id = '50000000-0000-4000-8000-000000000004'"))
                    .contains("근무 1 가능한 멤버 1명", "근무 2 가능한 멤버 2명", "근무 1·근무 2을 모두", "주간 최대 근무 5일");

            // 전역: 고정 데이터의 사람 글이 사본의 어느 표 어느 줄(공개물 표만 빼고)에도 한 번도 나오지 않는다.
            List<String> leakedAnywhere = originalsAnywhere(connection);
            assertThat(leakedAnywhere).as("사본 어딘가에 남은 원래 사람 글").isEmpty();

            // 구조 값 칸에 자유 글이 들어오기 시작하면 잡히게 — 길이 상한(긴 구조 값은 까닭과 함께 따로).
            List<String> tooLong = new ArrayList<>();
            for (EncryptedColumnScrubber.Column column : EncryptedColumnScrubber.textualColumns(connection)) {
                if (!EncryptedColumnScrubber.STRUCTURAL.containsKey(column.key())
                        || LONG_STRUCTURAL.contains(column.key())) {
                    continue;
                }
                String longest = single(
                        connection,
                        "SELECT COALESCE(MAX(length(" + column.name() + "::text)), 0) FROM " + column.table());
                if (Integer.parseInt(longest) > STRUCTURAL_MAX_LENGTH) {
                    tooLong.add(column.key() + " → " + longest);
                }
            }
            assertThat(tooLong)
                    .as("구조 값인데 " + STRUCTURAL_MAX_LENGTH + "자를 넘는 칸")
                    .isEmpty();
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

    /** 고정 데이터(world.sql)와 이 시험이 넣은 사람 글·바깥 id. 스크럽 뒤 어디에도 없어야 한다. */
    private static final List<String> WORLD_ORIGINALS = List.of(
            "지수",
            "민지",
            "서연",
            "준호",
            "하은",
            "도윤",
            "유예",
            "카페팀 공지",
            "ROOM-CAFE",
            "room-cafe",
            "GUILD-CAFE",
            "카페팀 서버",
            "fx-jisoo@example.com",
            "\"jisoo\"",
            "네이버 예약",
            "/calendar/booking/",
            "ios-evt-1",
            "ios-cal-1",
            "msg-1001",
            "바리스타",
            "캐셔",
            "오픈",
            "마감",
            "야간",
            "나이트",
            "\"데이\"",
            "알바",
            "운동",
            "kakao-123",
            "fx-apns-token",
            "치과",
            "카페팀 회식");

    /** 공개물만 든 표(운영자가 쓴 지시문·공지·약관·공휴일 등 — 칸이 모두 구조 값). 근무 말("마감" 등)이 흔히 들어 있어 전역 검사에서 뺀다. */
    private static final List<String> PUBLIC_CONTENT_TABLES = List.of(
            "flyway_schema_history",
            "ai_prompt_versions",
            "ai_prompt_activations",
            "notices",
            "notice_images",
            "policies",
            "integration_providers",
            "interpretation_relevance_anchors",
            "marketing_push_campaigns",
            "holidays",
            "holiday_rules",
            "banned_words",
            "color_themes");

    private static final int STRUCTURAL_MAX_LENGTH = 64;

    /** 길어도 되는 구조 값 — 운영자가 쓴 공개물, id·수만 든 JSON, 반복 규칙, 지시문 버전 이름, 해시. */
    private static final List<String> LONG_STRUCTURAL = List.of(
            "ai_prompt_versions.body",
            "notices.content",
            "notices.title",
            "policies.content",
            "marketing_push_campaigns.body",
            "marketing_push_campaigns.title",
            "integration_providers.consent_notice",
            "integration_providers.requirement_notice",
            "integration_providers.logo_url",
            "interpretation_relevance_anchors.text",
            "interpretation_relevance_anchors.embedding",
            "notice_images.url",
            "notice_images.object_key",
            "roster_candidates.assignments",
            "roster_candidates.previous_assignments",
            "roster_candidates.scores",
            "roster_solve_runs.shortages",
            "schedules.recurrence_rule",
            "schedules.milestone_days",
            "push_deliveries.notification_key",
            "interpretations.prompt_version",
            "proposal_category_recommendations.prompt_version",
            "ai_usage_records.prompt",
            // sha256 bytea(\\x + 64자) — 길이가 정해진 해시.
            "schedule_share_links.token_hash",
            "team_invites.code_hash",
            "team_invites.token_hash");

    /** 공개물 표를 뺀 모든 표의 줄 글(row_to_json)에서 찾은 원래 사람 글 — "표 ∋ 글". */
    private static List<String> originalsAnywhere(Connection connection) throws SQLException {
        List<String> found = new ArrayList<>();
        for (String table : tables(connection)) {
            if (PUBLIC_CONTENT_TABLES.contains(table)) {
                continue;
            }
            String text = single(
                    connection, "SELECT COALESCE(string_agg(row_to_json(t)::text, E'\\n'), '') FROM " + table + " t");
            for (String original : WORLD_ORIGINALS) {
                if (text.contains(original)) {
                    found.add(table + " ∋ " + original);
                }
            }
        }
        return found;
    }

    private static List<String> tables(Connection connection) throws SQLException {
        List<String> tables = new ArrayList<>();
        try (Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery("SELECT table_name FROM information_schema.tables"
                        + " WHERE table_schema = current_schema() AND table_type = 'BASE TABLE' ORDER BY 1")) {
            while (rows.next()) {
                tables.add(rows.getString(1));
            }
        }
        return tables;
    }

    /**
     * 재설계 PR-C: 개인 근무의 이름은 일정 칸(shift_name)이 아니라 시간대 줄이다. 시간대를 지운 근무의 복사값으로 만든 소속 없는 시간대의 이름들 —
     * 바꾼 뒤에는 달라야 한다.
     */
    private static final String TOMBSTONE_NAMES =
            "SELECT string_agg(name, ',' ORDER BY id) FROM shift_types WHERE category_id IS NULL AND roster_id IS NULL";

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
