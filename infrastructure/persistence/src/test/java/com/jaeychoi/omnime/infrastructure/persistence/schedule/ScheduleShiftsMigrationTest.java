package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.infrastructure.persistence.BlankPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.ProdShapeChecks;
import com.jaeychoi.omnime.infrastructure.persistence.ProdShapeWorld;
import com.jaeychoi.omnime.infrastructure.persistence.shift.ShiftTypeValues;

/**
 * 재설계 PR-C 마이그레이션(L1, {@code V20261101_2100}). 빈 DB를 {@link ProdShapeWorld#SCHEMA_VERSION}까지 올려 운영 모양 고정 데이터를 넣고,
 * 옮기기 전 값을 옛 스키마(일정의 근무 칸·roster_id, 근무표 규칙 JSON, 연장·질문의 user_id)로 읽어 둔 뒤 끝까지(A·B·C) 올려 줄 단위로 견준다.
 *
 * <ul>
 *   <li>개인 근무마다(시간대 있음·시간대를 지운 복사값·같은 날 지운 근무, 지운 일정 포함) ShiftTypeValues로 읽은 약칭·이름·색·휴게가 옛 복사값과 같고
 *       근무 날도 같다. 복사값이 지금 시간대 값과 다르면 그 값의 이력 줄을 가리킨다. 시간대를 지운 근무는 그 값으로 만든 소속 없는 지운 시간대를
 *       가리키고, 같은 날 둘이면 줄을 나눈다
 *   <li>근무표 근무마다(게시본·빠진 칸 세 예외, 지운 일정 포함) 근무 줄 = 그 칸의 시간대·날, 값은 옛 규칙 JSON의 근무 값, 성격은 SHIFT. 완전히 지운
 *       모임의 근무(근무표 행이 없다)는 근무가 아니다
 *   <li>연장·질문은 같은 줄이 schedule_id 하나를 열쇠로 남고, 남긴 사람은 일정 주인이다
 *   <li>옛 칸·제약·색인이 없고 제약 트리거가 같은 날 같은 시간대 둘을 잠금 없이 넣는 길에서도 막는다(근무표 시간대는 사람마다)
 *   <li>연습 수 세기(전후)가 맞고 점검 조회문(옮긴 뒤 판)이 0줄
 * </ul>
 *
 * <p>고정 데이터(world.sql)는 고치지 않는다. 이 시험만 넣기 뒤에 {@link #EXTRA_SHAPES}를 더한다 — 시간대를 넣은 뒤 이름을 고친 나이트(복사값이 지금 값과
 * 다르다), 시간대를 지운 근무와 같은 값의 근무 둘(다른 날·같은 날).
 */
@Testcontainers
class ScheduleShiftsMigrationTest {

    @Container
    private static final BlankPostgres POSTGRES = new BlankPostgres();

    private static final String MINJI = "a1000000-0000-4000-8000-000000000002";
    private static final String NIGHT_TYPE = "5f000002-0000-4000-8000-000000000002";
    private static final String NIGHT_SHIFT = "5c000000-0000-4000-8000-000000000202";
    private static final String ORPHAN = "5c000000-0000-4000-8000-000000000203";
    private static final String ORPHAN_OTHER_DAY = "5c000000-0000-4000-8000-0000000002a1";
    private static final String ORPHAN_SAME_DAY = "5c000000-0000-4000-8000-0000000002a2";
    private static final String PURGED_TEAM_SHIFT = "5c000000-0000-4000-8000-000000000452";

    /**
     * 고정 데이터에 없는 모양. 나이트 시간대 이름을 근무를 넣은 뒤 고쳤다(옛 코드는 값만 바꾸고 이력을 두지 않았다 — 202의 복사값 "나이트"가 지금 값
     * "야간"과 다르다). 시간대를 지운 근무 203과 같은 값의 근무 둘: 다른 날(같은 지운 시간대를 함께 가리킨다), 같은 날 지운 것(줄을 나눈다).
     */
    private static final String EXTRA_SHAPES =
            """
            UPDATE category_shift_types SET name = '야간', updated_at = now() WHERE id = '5f000002-0000-4000-8000-000000000002';
            CREATE TEMPORARY TABLE extra_orphans AS SELECT * FROM schedules WHERE id = '5c000000-0000-4000-8000-000000000203';
            UPDATE extra_orphans SET id = '5c000000-0000-4000-8000-0000000002a1', start_at = start_at - interval '1 day',
                   end_at = end_at - interval '1 day', shift_date = shift_date - 1;
            INSERT INTO schedules SELECT * FROM extra_orphans;
            UPDATE extra_orphans SET id = '5c000000-0000-4000-8000-0000000002a2', start_at = start_at + interval '1 day',
                   end_at = end_at + interval '1 day', shift_date = shift_date + 1, deleted_at = now(), deleted_via = 'APP';
            INSERT INTO schedules SELECT * FROM extra_orphans;
            DROP TABLE extra_orphans;
            """;

    private static JdbcTemplate jdbc;
    private static List<Map<String, Object>> personalBefore;
    private static List<Map<String, Object>> rosterBefore;
    private static List<Map<String, Object>> overtimesBefore;
    private static List<Map<String, Object>> asksBefore;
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
        jdbc.execute(EXTRA_SHAPES);

        personalBefore = jdbc.queryForList(
                """
                SELECT id::text AS schedule, user_id::text AS owner, shift_type_id::text AS type, shift_code AS code,
                       shift_name AS name, shift_color AS color, shift_break_minutes AS break_minutes,
                       shift_date::text AS day, deleted_at IS NOT NULL AS deleted
                  FROM schedules WHERE shift_code IS NOT NULL ORDER BY id
                """);
        // 옛 근무표 근무: 일정의 roster_id + 일정을 가리키던 칸 중 게시 차수 이하의 최신(옛 shiftsOfSchedules)과 그 칸의 규칙 JSON 근무 값.
        rosterBefore = jdbc.queryForList(
                """
                SELECT s.id::text AS schedule, s.roster_id::text AS roster, a.shift_id AS rule, a.work_date::text AS day,
                       x ->> 'code' AS code, x ->> 'name' AS name, x ->> 'color' AS color,
                       (x ->> 'breakMinutes')::int AS break_minutes, s.deleted_at IS NOT NULL AS deleted
                  FROM schedules s
                  JOIN rosters r ON r.id = s.roster_id
                  JOIN LATERAL (SELECT * FROM roster_assignments a
                                 WHERE a.schedule_id = s.id AND a.revision <= r.published_revision
                                 ORDER BY a.revision DESC LIMIT 1) a ON TRUE
                  JOIN LATERAL jsonb_array_elements(r.rules -> 'shifts') x ON x ->> 'id' = a.shift_id
                 ORDER BY s.id
                """);
        overtimesBefore = jdbc.queryForList(
                """
                SELECT o.schedule_id::text AS schedule, o.user_id::text AS owner, o.minutes, o.side, encode(o.note_enc, 'hex') AS note
                  FROM shift_overtimes o ORDER BY 1
                """);
        asksBefore = jdbc.queryForList(
                """
                SELECT a.schedule_id::text AS schedule, a.user_id::text AS owner, a.asked_at::text AS asked, a.answer,
                       a.answered_at::text AS answered
                  FROM shift_overtime_asks a ORDER BY 1
                """);
        rehearsalBefore = rehearsalCounts("counts.sql");

        migrate(MigrationVersion.LATEST);
    }

    @Test
    void everyPersonalShiftReadsTheValuesItWasCopiedWith() {
        assertThat(personalBefore).hasSizeGreaterThanOrEqualTo(7);
        ShiftTypeValues values = new ShiftTypeValues(new NamedParameterJdbcTemplate(jdbc));
        List<String> differ = new ArrayList<>();
        for (Map<String, Object> before : personalBefore) {
            String schedule = (String) before.get("schedule");
            Map<String, Object> row = jdbc.queryForMap(
                    """
                    SELECT f.shift_type_id, f.shift_type_revision, f.shift_date::text AS day, st.category_id, st.roster_id,
                           st.deleted_at IS NOT NULL AS deleted
                      FROM schedule_shifts f JOIN shift_types st ON st.id = f.shift_type_id WHERE f.schedule_id = ?::uuid
                    """,
                    schedule);
            ShiftTypeValues.Value value =
                    values.at((UUID) row.get("shift_type_id"), (Integer) row.get("shift_type_revision"));
            boolean same = Objects.equals(value.code(), before.get("code"))
                    && Objects.equals(value.name(), before.get("name"))
                    && Objects.equals(value.color(), before.get("color"))
                    && Objects.equals(value.breakMinutes(), before.get("break_minutes"))
                    && Objects.equals(row.get("day"), before.get("day"))
                    && row.get("roster_id") == null;
            if (before.get("type") != null) {
                same &= before.get("type").equals(row.get("shift_type_id").toString());
            } else {
                same &= row.get("category_id") == null && Boolean.TRUE.equals(row.get("deleted"));
            }
            if (!same) {
                differ.add(schedule + " " + before + " → " + value + " " + row);
            }
        }
        assertThat(differ).as("옛 복사값과 다르게 읽히는 개인 근무").isEmpty();
    }

    @Test
    void aCopyThatDiffersFromTheShiftTypeNowPointsToAHistoryRowWithItsValues() {
        Map<String, Object> row = jdbc.queryForMap(
                """
                SELECT f.shift_type_revision, st.revision AS current_revision, st.name AS current_name, h.name AS history_name,
                       h.start_time::text AS history_start
                  FROM schedule_shifts f JOIN shift_types st ON st.id = f.shift_type_id
                  JOIN shift_type_history h ON h.shift_type_id = f.shift_type_id AND h.revision = f.shift_type_revision
                 WHERE f.schedule_id = ?::uuid
                """,
                NIGHT_SHIFT);
        assertThat(row)
                .containsEntry("shift_type_revision", 1)
                .containsEntry("current_revision", 2)
                .containsEntry("current_name", "야간")
                .containsEntry("history_name", "나이트")
                .containsEntry("history_start", "22:00:00");
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM shift_type_history WHERE shift_type_id = ?::uuid",
                        Long.class,
                        NIGHT_TYPE))
                .isEqualTo(1L);
    }

    @Test
    void copiesWhoseShiftTypeWasDeletedPointToTombstonesSplitOnTheSameDay() {
        Map<String, UUID> types = new LinkedHashMap<>();
        for (String schedule : List.of(ORPHAN, ORPHAN_OTHER_DAY, ORPHAN_SAME_DAY)) {
            types.put(
                    schedule,
                    jdbc.queryForObject(
                            "SELECT shift_type_id FROM schedule_shifts WHERE schedule_id = ?::uuid",
                            UUID.class,
                            schedule));
        }
        assertThat(types.get(ORPHAN)).as("같은 값·다른 날은 한 줄을 함께 가리킨다").isEqualTo(types.get(ORPHAN_OTHER_DAY));
        assertThat(types.get(ORPHAN_SAME_DAY)).as("같은 날이면 줄을 나눈다").isNotEqualTo(types.get(ORPHAN));
        assertThat(jdbc.queryForList(
                        """
                        SELECT name, code, color, break_minutes, start_time, end_time, category_id, roster_id, revision,
                               deleted_at IS NOT NULL AS deleted
                          FROM shift_types WHERE id = ?
                        """,
                        types.get(ORPHAN)))
                .singleElement()
                .satisfies(row -> assertThat(row)
                        .containsEntry("name", "이브닝")
                        .containsEntry("code", "E")
                        .containsEntry("color", "#FFAA00")
                        .containsEntry("break_minutes", null)
                        .containsEntry("start_time", null)
                        .containsEntry("category_id", null)
                        .containsEntry("roster_id", null)
                        .containsEntry("revision", 1)
                        .containsEntry("deleted", true));
    }

    @Test
    void everyRosterShiftKeepsItsCellShiftAndRuleValues() {
        assertThat(rosterBefore).extracting(row -> row.get("schedule")).doesNotContain(PURGED_TEAM_SHIFT);
        assertThat(rosterBefore).hasSizeGreaterThanOrEqualTo(9);
        ShiftTypeValues values = new ShiftTypeValues(new NamedParameterJdbcTemplate(jdbc));
        List<String> differ = new ArrayList<>();
        for (Map<String, Object> before : rosterBefore) {
            String schedule = (String) before.get("schedule");
            Map<String, Object> row = jdbc.queryForMap(
                    """
                    SELECT f.shift_type_id, f.shift_type_revision, f.shift_date::text AS day, st.roster_id::text AS roster,
                           st.rule_id, st.revision, (SELECT t.kind FROM team_schedules t WHERE t.schedule_id = s.id) AS team_category_type,
                           c.roster_id::text AS cell_roster
                      FROM schedule_shifts f JOIN shift_types st ON st.id = f.shift_type_id
                      JOIN schedules s ON s.id = f.schedule_id
                      JOIN roster_cells c ON c.schedule_id = f.schedule_id
                     WHERE f.schedule_id = ?::uuid
                    """,
                    schedule);
            ShiftTypeValues.Value value = values.at((UUID) row.get("shift_type_id"), (Integer) row.get("revision"));
            boolean same = row.get("shift_type_revision") == null
                    && before.get("roster").equals(row.get("roster"))
                    && before.get("roster").equals(row.get("cell_roster"))
                    && before.get("rule").equals(row.get("rule_id"))
                    && before.get("day").equals(row.get("day"))
                    && "SHIFT".equals(row.get("team_category_type"))
                    && Objects.equals(value.code(), before.get("code"))
                    && Objects.equals(value.name(), before.get("name"))
                    && Objects.equals(value.color(), before.get("color"))
                    && Objects.equals(value.breakMinutes(), before.get("break_minutes"));
            if (!same) {
                differ.add(schedule + " " + before + " → " + value + " " + row);
            }
        }
        assertThat(differ).as("옛 칸·규칙과 다르게 읽히는 근무표 근무").isEmpty();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM schedule_shifts f JOIN shift_types st ON st.id = f.shift_type_id"
                                + " WHERE st.roster_id IS NOT NULL",
                        Long.class))
                .as("근무표 근무는 옛 근무표 근무(근무표가 있는 것)만큼")
                .isEqualTo(rosterBefore.size());
        assertThat(jdbc.queryForMap(
                        "SELECT (SELECT t.kind FROM team_schedules t WHERE t.schedule_id = s.id) AS team_category_type,"
                                + " EXISTS (SELECT 1 FROM schedule_shifts f WHERE f.schedule_id = s.id) AS shift"
                                + " FROM schedules s WHERE id = ?::uuid",
                        PURGED_TEAM_SHIFT))
                .as("완전히 지운 모임의 근무는 근무표 칸이 없어 근무가 아니다(지움 표시, 되살리지 않는다)")
                .containsEntry("team_category_type", "PLAIN")
                .containsEntry("shift", false);
    }

    @Test
    void overtimesAndAsksKeepTheirRowsKeyedByTheScheduleOfTheirOwner() {
        assertThat(overtimesBefore).isNotEmpty();
        assertThat(asksBefore).hasSizeGreaterThanOrEqualTo(3);
        assertThat(
                        jdbc.queryForList(
                                """
                        SELECT o.schedule_id::text AS schedule, s.user_id::text AS owner, o.minutes, o.side,
                               encode(o.note_enc, 'hex') AS note
                          FROM shift_overtimes o JOIN schedules s ON s.id = o.schedule_id ORDER BY 1
                        """))
                .isEqualTo(overtimesBefore);
        assertThat(
                        jdbc.queryForList(
                                """
                        SELECT a.schedule_id::text AS schedule, s.user_id::text AS owner, a.asked_at::text AS asked, a.answer,
                               a.answered_at::text AS answered
                          FROM shift_overtime_asks a JOIN schedules s ON s.id = a.schedule_id ORDER BY 1
                        """))
                .isEqualTo(asksBefore);
        for (String table : List.of("shift_overtimes", "shift_overtime_asks")) {
            assertThat(jdbc.queryForList(
                            "SELECT a.attname FROM pg_index i JOIN pg_attribute a ON a.attrelid = i.indrelid"
                                    + " AND a.attnum = ANY (i.indkey) WHERE i.indrelid = ?::regclass AND i.indisprimary",
                            String.class,
                            table))
                    .as(table + "의 열쇠")
                    .containsExactly("schedule_id");
        }
    }

    @Test
    void theOldColumnsAndIndexesAreGoneAndTheTriggerIsThere() {
        assertThat(jdbc.queryForList(
                        """
                        SELECT column_name FROM information_schema.columns
                         WHERE table_name = 'schedules' AND (column_name LIKE 'shift%' OR column_name = 'roster_id')
                        """,
                        String.class))
                .isEmpty();
        assertThat(jdbc.queryForList(
                        """
                        SELECT indexname FROM pg_indexes
                         WHERE indexname IN ('ux_schedules_shift_day', 'idx_schedules_shift_end', 'idx_schedules_roster')
                        """,
                        String.class))
                .isEmpty();
        assertThat(jdbc.queryForList(
                        "SELECT tgname FROM pg_trigger WHERE tgname LIKE '%shift%one_per_day' AND tgdeferrable AND tginitdeferred"
                                + " ORDER BY tgname",
                        String.class))
                .containsExactly("schedule_shifts_one_per_day", "schedules_shift_one_per_day");
    }

    /** 제약 트리거는 잠금(ShiftDayLock)을 지나지 않는 쓰기도 커밋에서 막는다 — 되살리기·바로 넣기. 근무표 시간대는 사람마다다. */
    @Test
    void theTriggerRefusesTwoLiveShiftsOfOnePersonWithoutAnyLock() {
        // 204는 201과 같은 날 같은 시간대로 지운 근무 — 되살리면 둘.
        assertThatThrownBy(() ->
                        jdbc.update("UPDATE schedules SET deleted_at = NULL, deleted_by = NULL, deleted_via = NULL"
                                + " WHERE id = '5c000000-0000-4000-8000-000000000204'"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("schedule_shifts_one_per_day");
        // 근무 줄을 같은 날 같은 시간대로 바로 바꿔도.
        assertThatThrownBy(() -> jdbc.update(
                        "UPDATE schedule_shifts SET shift_type_id = (SELECT shift_type_id FROM schedule_shifts"
                                + " WHERE schedule_id = '5c000000-0000-4000-8000-000000000201'),"
                                + " shift_date = (SELECT shift_date FROM schedule_shifts"
                                + " WHERE schedule_id = '5c000000-0000-4000-8000-000000000201')"
                                + " WHERE schedule_id = '5c000000-0000-4000-8000-000000000205'"))
                .isInstanceOf(DataIntegrityViolationException.class);
        // 근무표 시간대는 멤버가 함께 쓴다 — 다른 사람이면 같은 날 같은 근무가 둘이어도 된다(민지 I의 근무 줄을 서연 G와 같은 날·같은 근무로).
        try (Connection connection = connect();
                Statement statement = connection.createStatement()) {
            connection.setAutoCommit(false);
            statement.execute(
                    "UPDATE schedule_shifts SET shift_type_id = g.shift_type_id, shift_date = g.shift_date FROM schedule_shifts g"
                            + " WHERE g.schedule_id = '5c000000-0000-4000-8000-000000000507'"
                            + " AND schedule_shifts.schedule_id = '5c000000-0000-4000-8000-000000000509'");
            statement.execute("SET CONSTRAINTS ALL IMMEDIATE");
            connection.rollback();
        } catch (SQLException refused) {
            throw new AssertionError("다른 사람의 같은 날 같은 근무표 근무는 받아야 한다", refused);
        }
        assertThat(jdbc.queryForObject(
                        "SELECT deleted_at IS NOT NULL FROM schedules WHERE id = '5c000000-0000-4000-8000-000000000204'",
                        Boolean.class))
                .isTrue();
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
        assertThat(matched.keySet()).anyMatch(name -> name.startsWith("personal shifts"));
        matched.forEach((name, count) -> assertThat(count).as(name).isEqualTo(rehearsalBefore.get(name)));
        // 근무표 근무 = 옛 근무표 근무 - 근무표가 없어진 것(완전히 지운 모임).
        String[] roster = rehearsalBefore.get("roster shifts (alive / deleted)").split(" / ");
        long gone = Long.parseLong(
                rehearsalBefore.get("roster shifts whose roster is gone (purged team, not shifts after C)"));
        String[] linked = after.get(
                        "roster shifts linked by a roster cell (alive / deleted; before: roster shifts - roster gone)")
                .split(" / ");
        assertThat(Long.parseLong(linked[0]) + Long.parseLong(linked[1]))
                .isEqualTo(Long.parseLong(roster[0]) + Long.parseLong(roster[1]) - gone);
        assertThat(gone).isEqualTo(1L);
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
