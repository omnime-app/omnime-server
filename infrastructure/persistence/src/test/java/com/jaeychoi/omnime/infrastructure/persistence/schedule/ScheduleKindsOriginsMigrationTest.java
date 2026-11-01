package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.infrastructure.persistence.BlankPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.ProdShapeChecks;
import com.jaeychoi.omnime.infrastructure.persistence.ProdShapeWorld;

/**
 * 재설계 PR-E 마이그레이션(L1, {@code V20261101_2330}). 빈 DB를 {@link ProdShapeWorld#SCHEMA_VERSION}까지 올려 운영 모양 고정 데이터를 넣고(연습 수
 * 세기 "전"은 여기서), PR-D까지 올린 뒤 옛 모양(일정의 출처·읽기 전용·해석·메신저 칸, 기념일 칸, 마지막 수정 칸, 단계의 done_at, 완료 기록·사람마다
 * 체크, 회차 예외의 user_id)을 줄 단위로 읽어 두고 끝까지 올려 견준다. 지운 일정도 옮긴다.
 *
 * <ul>
 *   <li>출처: AI(앱·메신저 방)·아이폰 짝(CALENDAR_DEVICE)·서버 가져옴(CALENDAR_SERVER) 줄, 손으로 만든 일정(내보낸 짝 포함)은 줄 없음
 *   <li>기념일: 처음 해·며칠째 회차
 *   <li>단계 체크: 반복 없는 할 일은 done_at이 시작 날 체크로, 반복 할 일은 회차 체크 그대로, 고아 체크는 정리
 *   <li>체크: 혼자 하는 챌린지의 완료는 주인 줄, 함께하는 챌린지(공유·모임)는 사람마다 체크 그대로 — 다시 적힌 완료는 겹치지 않는다
 *   <li>회차 예외: 값 그대로(user_id 칸만 없음)
 *   <li>마지막 수정: 가장 새 EDITED 줄이 옛 칸(고친 사람·때)과 같다 — 10-09 전 공유 일정(0114)은 백필 줄, 넘김 줄(HANDED_OVER)은 아니다
 *   <li>옛 칸·표·색인이 없고, 종류 외래 키가 SET NULL이 아니며, 연습 수 세기가 맞고 점검 조회문이 0줄
 * </ul>
 */
@Testcontainers
class ScheduleKindsOriginsMigrationTest {

    @Container
    private static final BlankPostgres POSTGRES = new BlankPostgres();

    /** PR-D 마이그레이션 — PR-E 바로 앞. */
    private static final String BEFORE_E = "20261101.2300";

    private static JdbcTemplate jdbc;
    private static List<Map<String, Object>> schedulesBefore;
    private static List<Map<String, Object>> stepsBefore;
    private static List<Map<String, Object>> stepChecksBefore;
    private static List<Map<String, Object>> completionsBefore;
    private static List<Map<String, Object>> memberChecksBefore;
    private static List<Map<String, Object>> overridesBefore;
    private static long historyBefore;
    private static Map<String, String> rehearsalBefore;

    @BeforeAll
    static void migrateTheWorld() throws SQLException {
        try (Connection connection = connect();
                Statement statement = connection.createStatement()) {
            statement.execute("CREATE EXTENSION IF NOT EXISTS vector SCHEMA public");
        }
        migrate(MigrationVersion.fromVersion(ProdShapeWorld.SCHEMA_VERSION));
        try (Connection connection = connect()) {
            ProdShapeWorld.load(connection, ProdShapeWorld.today());
        }
        jdbc = new JdbcTemplate(
                new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
        rehearsalBefore = rehearsalCounts("counts.sql");

        migrate(MigrationVersion.fromVersion(BEFORE_E));
        schedulesBefore = jdbc.queryForList(
                """
                SELECT id::text AS id, source, read_only, interpretation_id::text AS interpretation, source_platform AS platform,
                       source_room_id AS room, source_channel_name AS channel, source_external_message_id AS message,
                       anniversary_since_year AS since_year, milestone_days, updated_by::text AS updated_by,
                       content_updated_at::text AS content_updated_at, deleted_at IS NOT NULL AS deleted, status,
                       (start_at AT TIME ZONE timezone)::date::text AS start_day, recurrence_rule
                  FROM schedules ORDER BY id
                """);
        stepsBefore = jdbc.queryForList(
                "SELECT id::text AS id, schedule_id::text AS schedule, done_at::text AS done_at FROM schedule_steps ORDER BY id");
        stepChecksBefore = jdbc.queryForList(
                """
                SELECT schedule_id::text AS schedule, step_id::text AS step, occurrence_date::text AS day, done_at::text AS done_at,
                       EXISTS (SELECT 1 FROM schedule_steps p WHERE p.id = k.step_id) AS step_alive
                  FROM schedule_step_checks k ORDER BY step_id, occurrence_date
                """);
        completionsBefore = jdbc.queryForList(
                """
                SELECT schedule_id::text AS schedule, occurred_on::text AS day, completed_at::text AS at
                  FROM schedule_completions ORDER BY schedule_id, occurred_on
                """);
        memberChecksBefore = jdbc.queryForList(
                """
                SELECT schedule_id::text AS schedule, occurred_on::text AS day, user_id::text AS user_id, checked_at::text AS at
                  FROM schedule_member_checks ORDER BY schedule_id, occurred_on, user_id
                """);
        overridesBefore = jdbc.queryForList(
                """
                SELECT schedule_id::text AS schedule, occurrence_date::text AS day, cancelled, start_at::text AS start_at,
                       end_at::text AS end_at, all_day, encode(title_enc, 'hex') AS title, encode(location_enc, 'hex') AS location
                  FROM schedule_occurrence_overrides ORDER BY schedule_id, occurrence_date
                """);
        historyBefore = jdbc.queryForObject("SELECT COUNT(*) FROM schedule_edit_history", Long.class);

        migrate(MigrationVersion.LATEST);
    }

    @Test
    void everyScheduleKeepsItsOriginAsTheFactOfHowItWasMade() {
        assertThat(schedulesBefore).extracting(row -> row.get("source")).contains("MANUAL", "AI", "CALENDAR");
        assertThat(schedulesBefore).anyMatch(row -> Boolean.TRUE.equals(row.get("deleted")));
        List<String> differ = new ArrayList<>();
        for (Map<String, Object> before : schedulesBefore) {
            List<Map<String, Object>> after = jdbc.queryForList(
                    """
                    SELECT kind, interpretation_id::text AS interpretation, platform, room_id AS room, channel_name AS channel,
                           external_message_id AS message
                      FROM schedule_origins WHERE schedule_id = ?::uuid
                    """,
                    before.get("id"));
            String expected =
                    switch ((String) before.get("source")) {
                        case "AI" -> "AI";
                        case "CALENDAR" -> Boolean.TRUE.equals(before.get("read_only"))
                                ? "CALENDAR_SERVER"
                                : "CALENDAR_DEVICE";
                        default -> null;
                    };
            if (expected == null) {
                if (!after.isEmpty()) {
                    differ.add(before.get("id") + " manual has an origin row");
                }
                continue;
            }
            if (after.size() != 1 || !expected.equals(after.getFirst().get("kind"))) {
                differ.add(before.get("id") + " kind " + after);
                continue;
            }
            for (String column : List.of("interpretation", "platform", "room", "channel", "message")) {
                if (!Objects.equals(before.get(column), after.getFirst().get(column))) {
                    differ.add(before.get("id") + "." + column);
                }
            }
        }
        assertThat(differ).isEmpty();

        // 고정 데이터의 출처 넷: 앱의 AI(0112), 메신저 방의 모임 AI(0403), 아이폰 짝(0115), 서버 가져옴(0116). 내보낸 짝(0101)은 손으로 만든 일정이다.
        assertThat(kindOf("5c000000-0000-4000-8000-000000000112")).isEqualTo("AI");
        assertThat(kindOf("5c000000-0000-4000-8000-000000000403")).isEqualTo("AI");
        assertThat(jdbc.queryForObject(
                        "SELECT room_id FROM schedule_origins WHERE schedule_id = '5c000000-0000-4000-8000-000000000403'",
                        String.class))
                .isEqualTo("ROOM-CAFE");
        assertThat(kindOf("5c000000-0000-4000-8000-000000000115")).isEqualTo("CALENDAR_DEVICE");
        assertThat(kindOf("5c000000-0000-4000-8000-000000000116")).isEqualTo("CALENDAR_SERVER");
        assertThat(kindOf("5c000000-0000-4000-8000-000000000101")).isNull();
    }

    @Test
    void anniversariesMoveToTheirSideRow() {
        List<String> differ = new ArrayList<>();
        for (Map<String, Object> before : schedulesBefore) {
            List<Map<String, Object>> after = jdbc.queryForList(
                    "SELECT since_year, milestone_days FROM schedule_anniversaries WHERE schedule_id = ?::uuid",
                    before.get("id"));
            boolean had = before.get("since_year") != null || before.get("milestone_days") != null;
            if (had != !after.isEmpty()
                    || (had
                            && (!Objects.equals(
                                            before.get("since_year"),
                                            after.getFirst().get("since_year"))
                                    || !Objects.equals(
                                            before.get("milestone_days"),
                                            after.getFirst().get("milestone_days"))))) {
                differ.add((String) before.get("id"));
            }
        }
        assertThat(differ).isEmpty();
        assertThat(jdbc.queryForMap("SELECT since_year, milestone_days FROM schedule_anniversaries"
                        + " WHERE schedule_id = '5c000000-0000-4000-8000-000000000107'"))
                .containsEntry("since_year", 2019)
                .containsEntry("milestone_days", "100,1000");
    }

    @Test
    void stepChecksLiveInOnePlace() {
        Map<String, Map<String, Object>> schedules = new LinkedHashMap<>();
        schedulesBefore.forEach(row -> schedules.put((String) row.get("id"), row));
        List<String> expected = new ArrayList<>();
        for (Map<String, Object> step : stepsBefore) {
            Map<String, Object> schedule = schedules.get(step.get("schedule"));
            boolean oneOff = "NONE".equals(schedule.get("recurrence_rule")) || schedule.get("recurrence_rule") == null;
            if (oneOff && step.get("done_at") != null) {
                expected.add(step.get("id") + "@" + schedule.get("start_day") + "=" + step.get("done_at"));
            }
        }
        for (Map<String, Object> check : stepChecksBefore) {
            Map<String, Object> schedule = schedules.get(check.get("schedule"));
            boolean oneOff = "NONE".equals(schedule.get("recurrence_rule")) || schedule.get("recurrence_rule") == null;
            if (Boolean.TRUE.equals(check.get("step_alive")) && !oneOff) {
                expected.add(check.get("step") + "@" + check.get("day") + "=" + check.get("done_at"));
            }
        }
        List<String> after = jdbc.queryForList(
                "SELECT step_id::text || '@' || occurrence_date::text || '=' || done_at::text FROM schedule_step_checks",
                String.class);
        assertThat(after).containsExactlyInAnyOrderElementsOf(expected);
        // 반복 없는 할 일(0103)의 해낸 단계 하나가 시작 날 체크로, 반복 할 일(0104)의 체크 셋은 그대로, 지운 단계의 고아 체크는 없다.
        assertThat(stepChecksBefore).anyMatch(check -> !Boolean.TRUE.equals(check.get("step_alive")));
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM schedule_step_checks WHERE schedule_id = '5c000000-0000-4000-8000-000000000103'",
                        Long.class))
                .isEqualTo(1L);
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM schedule_step_checks WHERE schedule_id = '5c000000-0000-4000-8000-000000000104'",
                        Long.class))
                .isEqualTo(3L);
        assertThat(columnExists("schedule_steps", "done_at")).isFalse();
    }

    @Test
    void completionsAndMemberChecksBecomeOneCheckTable() {
        Map<String, String> owners = new LinkedHashMap<>();
        jdbc.query("SELECT id::text AS id, user_id::text AS owner FROM schedules", rs -> {
            owners.put(rs.getString("id"), rs.getString("owner"));
        });
        List<String> expected = new ArrayList<>();
        memberChecksBefore.forEach(row -> expected.add(
                row.get("schedule") + "|" + row.get("day") + "|" + row.get("user_id") + "|" + row.get("at")));
        for (Map<String, Object> completion : completionsBefore) {
            String owner = owners.get((String) completion.get("schedule"));
            boolean checkedByOwner = memberChecksBefore.stream()
                    .anyMatch(row -> row.get("schedule").equals(completion.get("schedule"))
                            && row.get("day").equals(completion.get("day"))
                            && row.get("user_id").equals(owner));
            if (owner != null && !checkedByOwner) {
                expected.add(completion.get("schedule") + "|" + completion.get("day") + "|" + owner + "|"
                        + completion.get("at"));
            }
        }
        List<String> after = jdbc.queryForList(
                "SELECT schedule_id::text || '|' || occurred_on::text || '|' || user_id::text || '|' || checked_at::text"
                        + " FROM schedule_checks",
                String.class);
        assertThat(after).containsExactlyInAnyOrderElementsOf(expected);
        // 혼자 하는 챌린지(0105)는 주인 줄 둘, 함께하는 챌린지(0106)는 사람마다 셋 — D-4의 다시 적힌 완료는 주인의 체크와 겹친다.
        assertThat(checksOf("5c000000-0000-4000-8000-000000000105")).isEqualTo(2L);
        assertThat(checksOf("5c000000-0000-4000-8000-000000000106")).isEqualTo(3L);
        assertThat(checksOf("5c000000-0000-4000-8000-000000000407")).isEqualTo(3L);
        assertThat(jdbc.queryForObject(
                        "SELECT to_regclass('schedule_completions') IS NULL AND to_regclass('schedule_member_checks') IS NULL",
                        Boolean.class))
                .isTrue();
    }

    @Test
    void occurrenceOverridesKeepTheirValuesWithoutTheOwnerCopy() {
        List<Map<String, Object>> after = jdbc.queryForList(
                """
                SELECT schedule_id::text AS schedule, occurrence_date::text AS day, cancelled, start_at::text AS start_at,
                       end_at::text AS end_at, all_day, encode(title_enc, 'hex') AS title, encode(location_enc, 'hex') AS location
                  FROM schedule_occurrence_overrides ORDER BY schedule_id, occurrence_date
                """);
        assertThat(overridesBefore).hasSize(2);
        assertThat(after).isEqualTo(overridesBefore);
        assertThat(columnExists("schedule_occurrence_overrides", "user_id")).isFalse();
    }

    @Test
    void theLastEditIsTheNewestEditedHistoryRow() {
        List<String> differ = new ArrayList<>();
        for (Map<String, Object> before : schedulesBefore) {
            List<Map<String, Object>> last = jdbc.queryForList(
                    """
                    SELECT editor_id::text AS editor, created_at::text AS at FROM schedule_edit_history
                     WHERE schedule_id = ?::uuid AND kind = 'EDITED' ORDER BY created_at DESC, id DESC LIMIT 1
                    """,
                    before.get("id"));
            if (before.get("updated_by") == null) {
                if (!last.isEmpty()) {
                    differ.add(before.get("id") + " gained a last edit");
                }
                continue;
            }
            if (last.isEmpty()
                    || !before.get("updated_by").equals(last.getFirst().get("editor"))
                    || !before.get("content_updated_at").equals(last.getFirst().get("at"))) {
                differ.add(before.get("id") + " " + last);
            }
        }
        assertThat(differ).isEmpty();
        // 0114는 기록이 없던 10-09 전 공유 일정 — 바뀐 칸 없는 EDITED 줄 하나가 생겼다. 0113·0401은 같은 줄이 이미 있어 더하지 않는다.
        assertThat(jdbc.queryForObject(
                        """
                        SELECT COUNT(*) FROM schedule_edit_history
                         WHERE schedule_id = '5c000000-0000-4000-8000-000000000114' AND kind = 'EDITED' AND changes_enc IS NULL
                        """,
                        Long.class))
                .isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM schedule_edit_history", Long.class))
                .isEqualTo(historyBefore + 1);
    }

    @Test
    void theOldColumnsTablesAndIndexAreGone() {
        assertThat(schedulesBefore).allMatch(row -> "ACTIVE".equals(row.get("status")));
        for (String column : List.of(
                "status",
                "source",
                "read_only",
                "interpretation_id",
                "source_platform",
                "source_channel_name",
                "source_external_message_id",
                "source_room_id",
                "anniversary_since_year",
                "milestone_days",
                "updated_by",
                "content_updated_at")) {
            assertThat(columnExists("schedules", column)).as(column).isFalse();
        }
        assertThat(jdbc.queryForObject("SELECT to_regclass('idx_schedules_source_room') IS NULL", Boolean.class))
                .isTrue();
        assertThat(jdbc.queryForObject("SELECT pg_get_indexdef('idx_schedule_origins_room'::regclass)", String.class))
                .contains("lower((room_id)::text)");
        // 종류를 지워도 DB가 몰래 비우지 않는다 — 지우기 코드가 먼저 비운다.
        assertThat(jdbc.queryForList(
                        """
                        SELECT conrelid::regclass::text || ' ' || confdeltype::text FROM pg_constraint
                         WHERE conname IN ('schedules_category_id_fkey', 'schedule_members_category_id_fkey')
                        """,
                        String.class))
                .containsExactlyInAnyOrder("schedules a", "schedule_members a");
        assertThat(jdbc.queryForObject(
                        "SELECT confdeltype FROM pg_constraint WHERE conname = 'fk_schedule_step_checks_step'",
                        String.class))
                .isEqualTo("c");
    }

    @Test
    void theRehearsalCountsMatchBeforeAndAfter() {
        Map<String, String> after = rehearsalCounts("counts-after.sql");
        Map<String, String> matched = new LinkedHashMap<>();
        after.forEach((name, count) -> {
            if (name.endsWith(" (after)")) {
                String before = name.substring(0, name.length() - " (after)".length());
                assertThat(rehearsalBefore).as("counts.sql에 짝이 있다: " + before).containsKey(before);
                matched.put(before, count);
            }
        });
        assertThat(matched.keySet()).anyMatch(name -> name.startsWith("origin AI"));
        matched.forEach((name, count) -> assertThat(count).as(name).isEqualTo(rehearsalBefore.get(name)));
    }

    @Test
    void theInvariantChecksFindNothingAfterTheMigration() {
        List<String> broken = new ArrayList<>();
        for (ProdShapeChecks.Check check : ProdShapeChecks.all()) {
            Long rows = jdbc.queryForObject(check.countSql(), Long.class);
            if (rows != null && rows > 0) {
                broken.add(check.name() + " → " + rows);
            }
        }
        assertThat(broken).isEmpty();
    }

    private static String kindOf(String scheduleId) {
        return jdbc
                .queryForList("SELECT kind FROM schedule_origins WHERE schedule_id = ?::uuid", String.class, scheduleId)
                .stream()
                .findFirst()
                .orElse(null);
    }

    private static long checksOf(String scheduleId) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM schedule_checks WHERE schedule_id = ?::uuid", Long.class, scheduleId);
    }

    private static boolean columnExists(String table, String column) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name = ? AND column_name = ?)",
                Boolean.class,
                table,
                column));
    }

    private static Map<String, String> rehearsalCounts(String file) {
        String script;
        try {
            script = java.nio.file.Files.readString(
                    java.nio.file.Path.of("../../scripts/prod-rehearsal", file), StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("could not read " + file, e);
        }
        Map<String, String> counts = new LinkedHashMap<>();
        StringBuilder statement = new StringBuilder();
        for (String line : script.split("\n")) {
            if (line.strip().startsWith("--")) {
                continue;
            }
            statement.append(line).append('\n');
            if (line.strip().endsWith(";")) {
                String sql = statement.toString().strip();
                jdbc.query(sql.substring(0, sql.length() - 1), rs -> {
                    counts.put(rs.getString(2), rs.getString(3));
                });
                statement.setLength(0);
            }
        }
        return counts;
    }

    private static void migrate(MigrationVersion target) {
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations(MigrationLocations.all())
                .target(target)
                .load()
                .migrate();
    }

    private static Connection connect() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }
}
