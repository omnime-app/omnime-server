package com.jaeychoi.omnime.infrastructure.persistence;

import java.net.URI;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/**
 * 운영 사본 연습(설계 14절 L6)의 ③ — 로컬에 복원한 운영 사본의 잠근 칸({@code *_enc})을 <b>시험 열쇠로 잠근 가짜 값</b>으로 바꾼다. 운영 열쇠는
 * 필요 없고 쓰지도 않는다: 원래 값을 풀지 않고 덮어쓴다. 그 뒤로는 시험 열쇠로 뜬 서버가 이 사본을 읽을 수 있다(응답 대조 L4를 사본 회원 전체로).
 *
 * <p><b>칸마다 규칙이 정해져 있어야 한다.</b> 모르는 {@code _enc} 칸이 있으면 아무것도 바꾸지 않고 멈춘다 — 새 칸이 진짜 글을 품은 채 사본에 남는 일을
 * 막는다. 칸을 더한 마이그레이션은 {@link #RULES}에 줄을 더한다.
 *
 * <ul>
 *   <li>{@link Rule#TEXT} — 사람이 쓴 글. {@code "<뜻> <번호>"} 같은 짧은 가짜 글(길이 제한 안).
 *   <li>{@link Rule#JSON_EMPTY_ARRAY} — 서버가 JSON으로 읽는 칸. 빈 배열(읽혀야 하므로).
 *   <li>{@link Rule#CLEAR} — 비워도 되는 구조 칸(제안의 중간물). NULL.
 *   <li>{@link Rule#SECRET} — 연동 열쇠·초대·공유 토큰. 쓸 수 없는 가짜 값 — 사본에서 바깥에 닿지 않게.
 * </ul>
 *
 * <p>{@link #DROPPED_TABLES}는 줄째 지운다 — 대화 기록·받은 메시지처럼 재설계와 상관없고 남이 쓴 글이 통째로 든 표다.
 *
 * <p><b>로컬 주소에만 돈다</b>({@code localhost}·{@code 127.0.0.1}). 운영 주소를 넣으면 멈춘다.
 */
public final class EncryptedColumnScrubber {

    enum Rule {
        TEXT,
        JSON_EMPTY_ARRAY,
        CLEAR,
        SECRET
    }

    /** 줄째 지우는 표(재설계 밖, 남이 쓴 글·모델 출력이 통째로 든 기록). 지우는 차례대로 — 딸린 표부터. */
    static final List<String> DROPPED_TABLES = List.of(
            "interpretation_job_messages",
            "interpretation_job_answers",
            "interpretation_job_views",
            "integration_poll_outbox",
            "integration_received_messages",
            "ai_pending_actions",
            "ai_conversation_messages");

    /** 칸 → 규칙. 지우는 표의 칸은 여기 없다. */
    static final Map<String, Rule> RULES = new LinkedHashMap<>();

    static {
        for (String text : List.of(
                "interpretations.original_message_enc",
                "interpretations.proposed_title_enc",
                "interpretations.proposed_new_title_enc",
                "interpretations.proposed_description_enc",
                "interpretations.proposed_location_enc",
                "memos.text_enc",
                "roster_requests.note_enc",
                "roster_swaps.message_enc",
                "roster_templates.name_enc",
                "rosters.title_enc",
                "rosters.location_enc",
                "rosters.notes_enc",
                "schedule_course_stops.title_enc",
                "schedule_course_stops.location_enc",
                "schedule_course_stops.memo_enc",
                "schedule_occurrence_overrides.title_enc",
                "schedule_occurrence_overrides.location_enc",
                "schedule_share_links.label_enc",
                "schedule_steps.title_enc",
                "schedules.title_enc",
                "schedules.description_enc",
                "schedules.location_enc",
                "shift_overtimes.note_enc",
                "team_time_polls.title_enc",
                "team_time_polls.location_enc",
                "team_time_polls.notes_enc",
                "teams.name_enc",
                "teams.description_enc")) {
            RULES.put(text, Rule.TEXT);
        }
        RULES.put("schedule_edit_history.changes_enc", Rule.JSON_EMPTY_ARRAY);
        for (String structured : List.of(
                "interpretations.asked_team_settings_enc",
                "interpretations.cancelled_copies_enc",
                "interpretations.course_before_enc",
                "interpretations.course_edits_enc",
                "interpretations.proposed_category_miss_enc",
                "interpretations.proposed_course_enc",
                "interpretations.proposed_settings_enc",
                "interpretations.proposed_steps_enc",
                "interpretations.result_enc",
                "interpretations.step_edits_enc",
                "interpretations.steps_before_enc",
                "interpretations.target_reference_enc")) {
            RULES.put(structured, Rule.CLEAR);
        }
        for (String secret : List.of(
                "calendar_connections.credential_enc",
                "integration_connections.access_token_enc",
                "integration_connections.refresh_token_enc",
                "integration_message_subscriptions.secret_enc",
                "schedule_share_links.token_enc",
                "team_invites.token_enc",
                "team_invites.code_enc")) {
            RULES.put(secret, Rule.SECRET);
        }
    }

    private static final Set<String> LOCAL_HOSTS = Set.of("localhost", "127.0.0.1", "::1", "[::1]");

    private EncryptedColumnScrubber() {}

    /** {@code <jdbc-url> <user>} — 비밀번호는 묻지 않는다(로컬 컨테이너는 trust 인증). */
    public static void main(String[] args) throws SQLException {
        if (args.length < 2) {
            System.err.println("usage: EncryptedColumnScrubber <jdbc:postgresql://127.0.0.1:PORT/DB> <user>");
            System.exit(2);
        }
        requireLocal(args[0]);
        try (Connection connection = DriverManager.getConnection(args[0], args[1], "")) {
            Map<String, Long> changed = scrub(connection, ProdShapeWorld.testCipher());
            changed.forEach((column, rows) -> System.out.println(column + "\t" + rows));
            System.out.println("scrubbed " + changed.size() + " columns/tables with the TEST key");
        }
    }

    static void requireLocal(String jdbcUrl) {
        if (!jdbcUrl.startsWith("jdbc:postgresql://")) {
            throw new IllegalArgumentException("not a postgres jdbc url");
        }
        String host = URI.create(jdbcUrl.substring("jdbc:".length())).getHost();
        if (host == null || !LOCAL_HOSTS.contains(host)) {
            throw new IllegalArgumentException("refusing to scrub a non-local database: " + host);
        }
    }

    /** 한 트랜잭션. 바꾼 칸(표.칸) → 줄 수, 지운 표 → 지운 줄 수. */
    public static Map<String, Long> scrub(Connection connection, DataCipher cipher) throws SQLException {
        Map<String, List<String>> columns = encryptedColumns(connection);
        List<String> unknown = new ArrayList<>();
        columns.forEach((table, names) -> {
            if (!DROPPED_TABLES.contains(table)) {
                names.stream()
                        .map(name -> table + "." + name)
                        .filter(column -> !RULES.containsKey(column))
                        .forEach(unknown::add);
            }
        });
        if (!unknown.isEmpty()) {
            throw new IllegalStateException("encrypted columns without a scrub rule (add them to RULES): " + unknown);
        }
        Map<String, Long> changed = new TreeMap<>();
        boolean auto = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try {
            for (String table : DROPPED_TABLES) {
                if (columns.containsKey(table)) {
                    try (Statement statement = connection.createStatement()) {
                        changed.put(table + " (rows deleted)", (long) statement.executeUpdate("DELETE FROM " + table));
                    }
                }
            }
            for (Map.Entry<String, List<String>> table : columns.entrySet()) {
                if (!DROPPED_TABLES.contains(table.getKey())) {
                    changed.putAll(scrubTable(connection, table.getKey(), table.getValue(), cipher));
                }
            }
            connection.commit();
        } catch (SQLException | RuntimeException e) {
            connection.rollback();
            throw e;
        } finally {
            connection.setAutoCommit(auto);
        }
        return changed;
    }

    private static Map<String, Long> scrubTable(
            Connection connection, String table, List<String> names, DataCipher cipher) throws SQLException {
        // 줄마다 그 표의 잠근 칸을 한 번에 덮는다 — 칸마다 따로 고치면 ctid가 바뀌어 다음 칸이 줄을 잃는다.
        String select = "SELECT ctid::text AS row_id, "
                + String.join(
                        ", ",
                        names.stream()
                                .map(name -> "(" + name + " IS NOT NULL) AS " + name)
                                .toList()) + " FROM " + table;
        String update = "UPDATE " + table + " SET "
                + String.join(", ", names.stream().map(name -> name + " = ?").toList()) + " WHERE ctid = ?::tid";
        Map<String, Long> counts = new TreeMap<>();
        long row = 0;
        try (Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery(select);
                PreparedStatement write = connection.prepareStatement(update)) {
            while (rows.next()) {
                row++;
                for (int i = 0; i < names.size(); i++) {
                    String name = names.get(i);
                    boolean present = rows.getBoolean(name);
                    byte[] value = present ? fake(table + "." + name, row, cipher) : null;
                    write.setBytes(i + 1, value);
                    if (present) {
                        counts.merge(table + "." + name, 1L, Long::sum);
                    }
                }
                write.setString(names.size() + 1, rows.getString("row_id"));
                write.addBatch();
            }
            write.executeBatch();
        }
        return counts;
    }

    private static byte[] fake(String column, long row, DataCipher cipher) {
        return switch (RULES.get(column)) {
            case TEXT -> cipher.seal(meaningOf(column) + " " + row);
            case JSON_EMPTY_ARRAY -> cipher.seal("[]");
            case CLEAR -> null;
            case SECRET -> cipher.seal("scrubbed-" + row);
        };
    }

    /** 가짜 글의 앞말 — 칸 이름에서. 짧게 둬서 이름·제목 길이 제한 안에 든다. */
    private static String meaningOf(String column) {
        String name = column.substring(column.indexOf('.') + 1);
        if (name.contains("title")) {
            return "제목";
        }
        if (name.contains("location")) {
            return "장소";
        }
        if (name.startsWith("name") || name.equals("label_enc")) {
            return "이름";
        }
        if (name.contains("message")) {
            return "말";
        }
        return "메모";
    }

    /** 표 → 잠근 칸(bytea, 이름이 _enc로 끝남). 이름 차례. */
    private static Map<String, List<String>> encryptedColumns(Connection connection) throws SQLException {
        Map<String, List<String>> columns = new TreeMap<>();
        try (Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery(
                        """
                        SELECT c.table_name, c.column_name
                          FROM information_schema.columns c
                          JOIN information_schema.tables t ON t.table_schema = c.table_schema AND t.table_name = c.table_name
                         WHERE c.table_schema = current_schema() AND t.table_type = 'BASE TABLE'
                           AND c.column_name LIKE '%\\_enc' AND c.data_type = 'bytea'
                         ORDER BY c.table_name, c.column_name
                        """)) {
            while (rows.next()) {
                columns.computeIfAbsent(rows.getString(1), unused -> new ArrayList<>())
                        .add(rows.getString(2));
            }
        }
        return columns;
    }
}
