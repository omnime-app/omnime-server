package com.jaeychoi.omnime.infrastructure.persistence.roster;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.infrastructure.persistence.BlankPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.ProdShapeChecks;
import com.jaeychoi.omnime.infrastructure.persistence.ProdShapeWorld;

/**
 * 재설계 PR-A 마이그레이션(L1, {@code V20261101_1010}). 빈 DB를 {@link ProdShapeWorld#SCHEMA_VERSION}까지 올려 운영 모양 고정 데이터를 넣고,
 * 옮기기 전 값을 지금 스키마로 읽어 둔 뒤 나머지를 올려 줄 단위로 견준다.
 *
 * <ul>
 *   <li>근무표마다(지운 근무표 포함) 규칙 JSON을 지금 코드(RuleBookJson)로 읽은 것과 표에서 조립한 것이 같다 — 근무·포지션·필요 인원·조건·짝·
 *       공휴일·바꾸기
 *   <li>근무 id를 글로 담던 표마다 줄마다 같은 근무·포지션(열쇠·이름·약칭)을 가리킨다
 *   <li>계산 결과 JSON 안의 칸이 같은 차례로 같은 근무·포지션의 새 UUID를 가리킨다
 *   <li>개인 근무 시간대는 값 그대로 revision 1, 이력 없음. 일정의 시간대 외래 키는 새 표를 가리킨다
 *   <li>틀(roster_templates.body)은 JSON 그대로
 * </ul>
 *
 * <p><b>이 마이그레이션까지만 올린다</b>({@link #THIS_MIGRATION}) — 뒤 PR(B~)이 배정 표·계산 JSON을 다시 옮기므로 끝까지 올리면 이 시험이 보는
 * 모양이 남지 않는다. 끝까지 올린 뒤의 점검 조회문(invariants.sql)과 연습 수 세기는 끝까지 올리는 시험(ProdShapeWorldTest·
 * RosterCellsMigrationTest)이 본다. 여기서는 연습 수 세기의 A 갈래만 맞댄다.
 *
 * <p>고정 데이터(world.sql)는 고치지 않는다. 이 시험만 넣기 뒤에 근무표 둘의 rules를 바꿔 짝·바꾸기 값·swap 없는 옛 덩어리를 더 다룬다(아래
 * {@link #EXTRA_SHAPES}).
 */
@Testcontainers
class ShiftTypesAndRosterRulesMigrationTest {

    @Container
    private static final BlankPostgres POSTGRES = new BlankPostgres();

    /** 이 시험이 보는 마이그레이션(V20261101_1010). */
    private static final MigrationVersion THIS_MIGRATION = MigrationVersion.fromVersion("20261101.1010");

    private static final String CAFE = "0f000000-0000-4000-8000-000000000001";
    private static final String REQUESTS = "0f000000-0000-4000-8000-000000000002";
    private static final String DELETED = "0f000000-0000-4000-8000-000000000003";
    private static final String JISU = "a1000000-0000-4000-8000-000000000001";
    private static final String MINJI = "a1000000-0000-4000-8000-000000000002";
    private static final String GONE_USER = "a1000000-0000-4000-8000-0000000000ee";

    /**
     * 고정 데이터에 없는 모양 — 짝 둘(하나는 이미 파기된 사람), 바꾸기 값을 기본과 다르게, 바꾸기 묶음 없는 옛 덩어리(읽을 때 기본값), 계산의
     * 부족 칸. 지운 근무표에 옛 덩어리를 둬 지운 근무표도 옮기는지 함께 본다.
     */
    private static final String EXTRA_SHAPES = "UPDATE rosters SET rules = jsonb_set(jsonb_set(rules, '{pairs}', '["
            + "{\"kind\":\"TOGETHER\",\"first\":\"" + JISU + "\",\"second\":\"" + MINJI
            + "\",\"from\":null,\"to\":null,\"hard\":true},"
            + "{\"kind\":\"APART\",\"first\":\"" + MINJI + "\",\"second\":\"" + GONE_USER
            + "\",\"from\":\"2026-12-01\",\"to\":\"2026-12-31\",\"hard\":false}]'),"
            + " '{swap}', '{\"enabled\":false,\"ownerApproval\":false,\"lockHours\":48}') WHERE id = '" + REQUESTS
            + "';"
            + " UPDATE rosters SET rules = rules - 'swap' WHERE id = '" + DELETED + "';"
            // 계산의 부족 칸(포지션 있는 칸·없는 칸) — 고정 데이터의 계산은 부족 칸이 없다.
            + " UPDATE roster_solve_runs SET shortages = '[{\"date\":\"2026-12-02\",\"shiftId\":\"close\",\"positionId\":"
            + "\"cashier\",\"needed\":1,\"available\":0,\"unavailableUserIds\":[\"" + MINJI + "\"]},"
            + "{\"date\":\"2026-12-03\",\"shiftId\":\"night\",\"positionId\":null,\"needed\":1,\"available\":0,"
            + "\"unavailableUserIds\":[]}]' WHERE id = '50000000-0000-4000-8000-000000000001'";

    private static final Map<UUID, RuleBook> RULES_BEFORE = new LinkedHashMap<>();
    private static final Map<String, List<Map<String, Object>>> REFS_BEFORE = new LinkedHashMap<>();
    private static List<Map<String, Object>> personalBefore;
    private static List<Map<String, Object>> templatesBefore;
    private static JdbcTemplate jdbc;
    private static Map<String, String> rehearsalBefore;
    private static List<String> baselineBroken;

    /** 옮기기 전 판 점검(invariants-baseline.sql, 연습 ④ before)이 기준 버전의 고정 데이터에서 0줄이다 — before 실행이 실제로 돈다. */
    @Test
    void theBaselineChecksRunOnTheOldSchemaAndFindNothing() {
        assertThat(ProdShapeChecks.baseline()).isNotEmpty();
        assertThat(baselineBroken).isEmpty();
    }

    /** 표마다 "줄의 열쇠 → 가리키는 근무 열쇠·포지션 열쇠". 옮기기 전은 글 칸 그대로, 뒤는 새 표를 이어 열쇠로. */
    private static final Map<String, String[]> REFERENCES = new LinkedHashMap<>();

    static {
        REFERENCES.put("assignments", new String[] {
            "SELECT id::text AS k, shift_id AS s, position_id AS p FROM roster_assignments ORDER BY 1",
            "SELECT a.id::text AS k, st.rule_id AS s, rp.rule_id AS p FROM roster_assignments a"
                    + " JOIN shift_types st ON st.id = a.shift_type_id LEFT JOIN roster_positions rp ON rp.id = a.position_id"
                    + " ORDER BY 1"
        });
        REFERENCES.put("day_demands", new String[] {
            "SELECT roster_id || ' ' || work_date || ' ' || count AS k, shift_id AS s, position_id AS p"
                    + " FROM roster_day_demands ORDER BY 1, 2, 3",
            "SELECT d.roster_id || ' ' || d.work_date || ' ' || d.count AS k, st.rule_id AS s, rp.rule_id AS p"
                    + " FROM roster_day_demands d JOIN shift_types st ON st.id = d.shift_type_id"
                    + " LEFT JOIN roster_positions rp ON rp.id = d.position_id ORDER BY 1, 2, 3"
        });
        REFERENCES.put("request_days", new String[] {
            "SELECT id::text AS k, shift_id AS s, NULL AS p FROM roster_request_days ORDER BY 1",
            "SELECT d.id::text AS k, st.rule_id AS s, NULL AS p FROM roster_request_days d"
                    + " LEFT JOIN shift_types st ON st.id = d.shift_type_id ORDER BY 1"
        });
        REFERENCES.put("asks", new String[] {
            "SELECT id::text AS k, shift_id AS s, position_id AS p FROM roster_asks ORDER BY 1",
            "SELECT a.id::text AS k, st.rule_id AS s, rp.rule_id AS p FROM roster_asks a"
                    + " JOIN shift_types st ON st.id = a.shift_type_id LEFT JOIN roster_positions rp ON rp.id = a.position_id"
                    + " ORDER BY 1"
        });
        REFERENCES.put("swap_cells", new String[] {
            "SELECT swap_id || ' ' || side AS k, shift_id AS s, position_id AS p FROM roster_swap_cells ORDER BY 1",
            "SELECT c.swap_id || ' ' || c.side AS k, st.rule_id AS s, rp.rule_id AS p FROM roster_swap_cells c"
                    + " JOIN shift_types st ON st.id = c.shift_type_id LEFT JOIN roster_positions rp ON rp.id = c.position_id"
                    + " ORDER BY 1"
        });
        REFERENCES.put("swap_shift_alerts", new String[] {
            "SELECT roster_id || ' ' || user_id || ' ' || work_date AS k, shift_id AS s, NULL AS p"
                    + " FROM roster_swap_shift_alerts ORDER BY 1",
            "SELECT a.roster_id || ' ' || a.user_id || ' ' || a.work_date AS k, st.rule_id AS s, NULL AS p"
                    + " FROM roster_swap_shift_alerts a JOIN shift_types st ON st.id = a.shift_type_id ORDER BY 1"
        });
        REFERENCES.put("member_positions", new String[] {
            "SELECT m.roster_id || ' ' || m.user_id || ' ' || e.o AS k, NULL AS s, e.p AS p"
                    + " FROM roster_members m, unnest(m.position_ids) WITH ORDINALITY e(p, o) ORDER BY 1",
            "SELECT mp.roster_id || ' ' || mp.user_id || ' ' || (mp.sort_order + 1) AS k, NULL AS s, rp.rule_id AS p"
                    + " FROM roster_member_positions mp JOIN roster_positions rp ON rp.id = mp.position_id ORDER BY 1"
        });
        // 계산 결과 JSON — 칸의 차례(o)까지 열쇠에 넣어 차례가 그대로인지 본다. 뒤는 UUID 글을 그 근무표의 표로 이어 열쇠로.
        for (String[] json : List.of(
                new String[] {"candidate_cells", "roster_candidates", "d.id", "d.roster_id", "d.assignments"},
                new String[] {"undo_cells", "roster_candidates", "d.id", "d.roster_id", "d.previous_assignments"},
                new String[] {"shortage_cells", "roster_solve_runs", "d.id", "d.roster_id", "d.shortages"})) {
            String from = " FROM " + json[1] + " d CROSS JOIN LATERAL jsonb_array_elements(CASE WHEN jsonb_typeof("
                    + json[4] + ") = 'array' THEN " + json[4] + " ELSE '[]' END) WITH ORDINALITY e(c, o)";
            REFERENCES.put(json[0], new String[] {
                "SELECT " + json[2] + " || ' ' || e.o || ' ' || COALESCE(e.c ->> 'userId', '') || ' '"
                        + " || (e.c ->> 'date') AS k, e.c ->> 'shiftId' AS s, e.c ->> 'positionId' AS p" + from
                        + " ORDER BY 1",
                "SELECT " + json[2] + " || ' ' || e.o || ' ' || COALESCE(e.c ->> 'userId', '') || ' '"
                        + " || (e.c ->> 'date') AS k, st.rule_id AS s, rp.rule_id AS p" + from
                        + " LEFT JOIN shift_types st ON st.roster_id = " + json[3]
                        + " AND st.id::text = e.c ->> 'shiftId'"
                        + " LEFT JOIN roster_positions rp ON rp.roster_id = " + json[3]
                        + " AND rp.id::text = e.c ->> 'positionId' ORDER BY 1"
            });
        }
    }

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

        jdbc.query("SELECT id, rules::text AS rules FROM rosters ORDER BY id", rs -> {
            RULES_BEFORE.put(rs.getObject("id", UUID.class), RuleBookJson.read(rs.getString("rules")));
        });
        REFERENCES.forEach((name, sql) -> REFS_BEFORE.put(name, jdbc.queryForList(sql[0])));
        personalBefore = jdbc.queryForList(
                "SELECT id, category_id, name, code, start_time, end_time, break_minutes, night, color, sort_order, created_at,"
                        + " updated_at FROM category_shift_types ORDER BY id");
        templatesBefore =
                jdbc.queryForList("SELECT id, body::text AS body, body_version FROM roster_templates ORDER BY id");

        rehearsalBefore = rehearsalCounts("counts.sql", null);
        baselineBroken = new ArrayList<>();
        for (ProdShapeChecks.Check check : ProdShapeChecks.baseline()) {
            Long rows = jdbc.queryForObject(check.countSql(), Long.class);
            if (rows != null && rows > 0) {
                baselineBroken.add(check.name() + " → " + rows);
            }
        }

        migrate(THIS_MIGRATION);
    }

    /** 운영 사본 연습의 수 세기(scripts/prod-rehearsal) — 옮기기 전 counts.sql과 뒤 counts-after.sql의 같은 이름 줄이 같은 수다. */
    @Test
    void theRehearsalCountsMatchBeforeAndAfter() {
        Map<String, String> after = rehearsalCounts("counts-after.sql", "'A'");
        Map<String, String> matched = new LinkedHashMap<>();
        after.forEach((name, count) -> {
            if (name.endsWith(" (after)")) {
                String before = name.substring(0, name.length() - " (after)".length());
                assertThat(rehearsalBefore).as("counts.sql에 짝이 있다: " + before).containsKey(before);
                matched.put(before, count);
            }
        });
        assertThat(matched).isNotEmpty();
        matched.forEach((name, count) -> assertThat(count).as(name).isEqualTo(rehearsalBefore.get(name)));
    }

    /** @param group 이 갈래({@code 'A'})의 줄만 돌린다 — 비면 전부. 뒤 갈래의 "뒤" 줄은 이 버전에 없는 표를 센다. */
    private static Map<String, String> rehearsalCounts(String file, String group) {
        String script;
        try {
            script = java.nio.file.Files.readString(
                    java.nio.file.Path.of("../../scripts/prod-rehearsal", file),
                    java.nio.charset.StandardCharsets.UTF_8);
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
                if (group != null && !sql.startsWith("SELECT " + group + ",")) {
                    statement.setLength(0);
                    continue;
                }
                jdbc.query(sql.substring(0, sql.length() - 1), rs -> {
                    counts.put(rs.getString(2), rs.getString(3));
                });
                statement.setLength(0);
            }
        }
        return counts;
    }

    /**
     * 이 마이그레이션 판의 표를 지금 코드({@link RosterRuleTables})로 읽는다. 지금 코드는 근무 짝을 근무 멤버 번호 칸으로 읽어(임시 멤버 서버 2,
     * {@code V20261104_2247}) 이 판에서는 칸 이름만 그 모양으로 바꿔 읽고 되돌린다 — 그 마이그레이션처럼 빈 칸(탈퇴 파기)이 든 짝은 뺀다. 지금
     * 줄의 근무 멤버 번호는 회원 번호와 같은 값이라(서버 1) 값은 그대로다.
     */
    private static Map<UUID, RuleBook> readWithTodaysCode() {
        try (Connection connection = connect()) {
            connection.setAutoCommit(false);
            try {
                JdbcTemplate one = new JdbcTemplate(
                        new org.springframework.jdbc.datasource.SingleConnectionDataSource(connection, true));
                one.execute("DELETE FROM roster_pairs WHERE first_user_id IS NULL OR second_user_id IS NULL");
                one.execute("ALTER TABLE roster_pairs RENAME COLUMN first_user_id TO first_member_id");
                one.execute("ALTER TABLE roster_pairs RENAME COLUMN second_user_id TO second_member_id");
                RosterRuleTables tables = new RosterRuleTables(new NamedParameterJdbcTemplate(one));
                Map<UUID, RosterRuleTables.Head> heads = new LinkedHashMap<>();
                one.query("SELECT * FROM rosters", rs -> {
                    heads.put(rs.getObject("id", UUID.class), RosterRuleTables.Head.of(rs));
                });
                return tables.readAll(heads);
            } finally {
                connection.rollback();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("could not read the rules", e);
        }
    }

    @Test
    void everyRosterReadsTheSameRulesFromTheTablesIncludingTheDeletedOne() {
        assertThat(RULES_BEFORE)
                .containsKeys(UUID.fromString(CAFE), UUID.fromString(REQUESTS), UUID.fromString(DELETED));
        Map<UUID, RuleBook> after = readWithTodaysCode();

        assertThat(after.keySet()).containsExactlyInAnyOrderElementsOf(RULES_BEFORE.keySet());
        for (Map.Entry<UUID, RuleBook> before : RULES_BEFORE.entrySet()) {
            RuleBook expected = before.getValue();
            if (before.getKey().equals(UUID.fromString(REQUESTS))) {
                // 파기된 사람과의 짝은 외래 키 SET NULL 모양으로 옮겨지고 규칙을 읽을 때 빠진다 — 걸 사람이 없다.
                expected = new RuleBook(
                        expected.version(),
                        expected.positions(),
                        expected.shifts(),
                        expected.demand(),
                        expected.holidayMode(),
                        expected.conditions(),
                        expected.pairs().subList(0, 1),
                        expected.swap());
            }
            assertThat(after.get(before.getKey())).as("근무표 %s", before.getKey()).isEqualTo(expected);
        }
        assertThat(after.get(UUID.fromString(REQUESTS)).swap().lockHours()).isEqualTo(48);
        assertThat(after.get(UUID.fromString(DELETED)).swap())
                .as("swap 없던 옛 덩어리는 읽을 때 채우던 기본값으로 옮긴다")
                .isEqualTo(com.jaeychoi.omnime.domain.roster.rules.SwapRules.DEFAULT);
        assertThat(jdbc.queryForList(
                        "SELECT first_user_id::text || '/' || COALESCE(second_user_id::text, 'null') FROM roster_pairs"
                                + " WHERE roster_id = ? ORDER BY sort_order",
                        String.class,
                        UUID.fromString(REQUESTS)))
                .containsExactly(JISU + "/" + MINJI, MINJI + "/null");
    }

    @Test
    void everyReferencePointsToTheSameShiftAndPosition() {
        for (Map.Entry<String, String[]> table : REFERENCES.entrySet()) {
            assertThat(jdbc.queryForList(table.getValue()[1]))
                    .as(table.getKey())
                    .isEqualTo(REFS_BEFORE.get(table.getKey()));
        }
        assertThat(REFS_BEFORE.values()).allSatisfy(rows -> assertThat(rows).isNotEmpty());
    }

    @Test
    void jsonCellsNowHoldTheNewIdsOfTheirOwnRoster() {
        List<String> shiftIds = jdbc.queryForList(
                "SELECT DISTINCT c ->> 'shiftId' FROM roster_candidates d, jsonb_array_elements(d.assignments) c",
                String.class);
        assertThat(shiftIds).isNotEmpty().allSatisfy(id -> assertThat(UUID.fromString(id))
                .isNotNull());
        assertThat(jdbc.queryForObject(
                        """
                        SELECT COUNT(*) FROM roster_candidates d, jsonb_array_elements(d.previous_assignments) c
                         WHERE NOT EXISTS (SELECT 1 FROM shift_types st WHERE st.roster_id = d.roster_id AND st.id::text = c ->> 'shiftId')
                        """,
                        Long.class))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM roster_candidates d, jsonb_array_elements(d.previous_assignments) c"
                                + " WHERE c ? 'origin' AND c ? 'waived' AND c ? 'forced'",
                        Long.class))
                .as("되돌리기 사진의 다른 칸은 그대로")
                .isPositive();
    }

    @Test
    void rosterShiftTypesCarryTheJsonValuesAndKeepTheirKeys() {
        List<Map<String, Object>> cafe = jdbc.queryForList(
                "SELECT rule_id, name, code, start_time::text AS s, end_time::text AS e, break_minutes, night, color, revision,"
                        + " deleted_at FROM shift_types WHERE roster_id = ? ORDER BY sort_order",
                UUID.fromString(CAFE));
        assertThat(cafe).extracting(row -> row.get("rule_id")).containsExactly("open", "close", "night");
        assertThat(cafe).extracting(row -> row.get("code")).containsExactly("D", "E", "N");
        assertThat(cafe).extracting(row -> row.get("color")).containsExactly(null, "#FF7700", null);
        assertThat(cafe).extracting(row -> row.get("e")).containsExactly("15:00:00", "23:00:00", "07:00:00");
        assertThat(cafe).extracting(row -> row.get("revision")).containsOnly(1);
        assertThat(cafe).extracting(row -> row.get("deleted_at")).containsOnly((Object) null);
        assertThat(jdbc.queryForList(
                        "SELECT rule_id || ':' || name || ':' || short_name FROM roster_positions WHERE roster_id = ?"
                                + " ORDER BY sort_order",
                        String.class,
                        UUID.fromString(CAFE)))
                .containsExactly("barista:바리스타:바", "cashier:캐셔:캐");
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM shift_types WHERE roster_id = ?", Long.class, UUID.fromString(DELETED)))
                .as("지운 근무표도 옮긴다")
                .isEqualTo(3L);
    }

    @Test
    void personalShiftTypesKeepTheirValuesAtRevisionOne() {
        assertThat(jdbc.queryForList(
                        "SELECT id, category_id, name, code, start_time, end_time, break_minutes, night, color, sort_order,"
                                + " created_at, updated_at FROM shift_types WHERE category_id IS NOT NULL ORDER BY id"))
                .isEqualTo(personalBefore)
                .isNotEmpty();
        assertThat(jdbc.queryForList(
                        "SELECT DISTINCT revision FROM shift_types WHERE category_id IS NOT NULL", Integer.class))
                .containsExactly(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM shift_type_history", Long.class))
                .isZero();
        assertThat(jdbc.queryForObject(
                        """
                        SELECT ccu.table_name FROM information_schema.referential_constraints rc
                          JOIN information_schema.key_column_usage kcu ON kcu.constraint_name = rc.constraint_name
                          JOIN information_schema.constraint_column_usage ccu ON ccu.constraint_name = rc.unique_constraint_name
                         WHERE kcu.table_name = 'schedules' AND kcu.column_name = 'shift_type_id'
                        """,
                        String.class))
                .as("개인 근무 일정의 시간대 외래 키는 새 표를 가리킨다(일정 칸 이동은 PR-C)")
                .isEqualTo("shift_types");
    }

    @Test
    void templatesStayJson() {
        assertThat(jdbc.queryForList("SELECT id, body::text AS body, body_version FROM roster_templates ORDER BY id"))
                .isEqualTo(templatesBefore);
    }

    @Test
    void oldColumnsAreGone() {
        assertThat(jdbc.queryForList(
                        """
                        SELECT table_name || '.' || column_name FROM information_schema.columns
                         WHERE (table_name = 'rosters' AND column_name IN ('rules', 'rules_version'))
                            OR (table_name = 'roster_members' AND column_name = 'position_ids')
                            OR (table_name LIKE 'roster_%' AND column_name = 'shift_id')
                            OR table_name = 'category_shift_types'
                        """,
                        String.class))
                .isEmpty();
    }

    @Test
    void tablesRefuseAShiftOrPositionOfAnotherRoster() {
        UUID otherShift = jdbc.queryForObject(
                "SELECT id FROM shift_types WHERE roster_id = ? AND rule_id = 'open'",
                UUID.class,
                UUID.fromString(REQUESTS));
        UUID otherPosition = jdbc.queryForObject(
                "SELECT id FROM roster_positions WHERE roster_id = ? AND rule_id = 'barista'",
                UUID.class,
                UUID.fromString(REQUESTS));

        assertThatThrownBy(() -> jdbc.update(
                        "UPDATE roster_assignments SET shift_type_id = ? WHERE id = '0a000000-0000-4000-8000-000000000301'",
                        otherShift))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(
                        "UPDATE roster_day_demands SET position_id = ? WHERE roster_id = ? AND count = 2",
                        otherPosition,
                        UUID.fromString(CAFE)))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(
                        "UPDATE shift_types SET code = 'E' WHERE roster_id = ? AND rule_id = 'open'",
                        UUID.fromString(CAFE)))
                .as("살아 있는 약칭은 근무표 안에서 하나(지연 검사라 문장 끝이 아니라 트랜잭션 끝에 막힌다)")
                .isInstanceOf(DataIntegrityViolationException.class);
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
