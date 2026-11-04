package com.jaeychoi.omnime.infrastructure.persistence.roster;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.roster.AssignmentOrigin;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.ScheduledShift;
import com.jaeychoi.omnime.infrastructure.persistence.BlankPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.ProdShapeChecks;
import com.jaeychoi.omnime.infrastructure.persistence.ProdShapeWorld;

/**
 * 재설계 PR-B 마이그레이션(L1, {@code V20261101_1500}). 빈 DB를 {@link ProdShapeWorld#SCHEMA_VERSION}까지 올려 운영 모양 고정 데이터를 넣고,
 * 옮기기 전 값을 옛 스키마(차수마다 복사한 roster_assignments, 계산 JSON)로 읽어 둔 뒤 끝까지 올려 줄 단위로 견준다.
 *
 * <ul>
 *   <li>근무표마다(지운·미게시·대안 고르는 중 포함) 게시본 칸 = 옛 게시 차수의 줄, 다듬기 칸 = 게시 + 1 차수의 줄(바뀐 칸 표시 포함)
 *   <li>일정마다 칸이 정확히 하나 — 게시 예외 셋(501 지난날 그대로·502 지난날의 바뀐 칸·504 떠난 멤버의 이미 시작한 근무)이 그대로 이어진다
 *   <li>일정 → 근무 표시(shiftsOfSchedules)가 옛 조회(DISTINCT ON 차수)와 같은 칸을 읽는다
 *   <li>대안 칸·되돌리기 사진·부족 칸이 JSON과 같은 차례·같은 값, 지문은 지금 다듬기와 같을 때만 번호로
 *   <li>다시 보낸 신청 날은 최신만, 바꾸기 기록은 계정 파기에도 남는 외래 키, 상태와 게시 번호는 CHECK로 묶임
 *   <li>연습 수 세기(전후)가 맞고 점검 조회문(옮긴 뒤 판)이 0줄
 * </ul>
 *
 * <p>고정 데이터(world.sql)는 고치지 않는다. 이 시험만 넣기 뒤에 지문이 맞는 빈 칸 채우기·지문이 틀린 빈 칸 채우기·부족 칸을 더한다
 * ({@link #EXTRA_SHAPES}). 옮긴 뒤의 쓰기 길(다시 게시·바꾸기 반영·칸 고치기·멤버 빼기·고르기·되돌리기)은 RosterCellsMigratedWorldE2ETest가
 * 같은 세계로 돌린다.
 */
@Testcontainers
class RosterCellsMigrationTest {

    @Container
    private static final BlankPostgres POSTGRES = new BlankPostgres();

    private static final String CAFE = "0f000000-0000-4000-8000-000000000001";
    private static final String REQUESTS = "0f000000-0000-4000-8000-000000000002";
    private static final String DELETED = "0f000000-0000-4000-8000-000000000003";
    private static final String UNPUBLISHED = "0f000000-0000-4000-8000-000000000004";
    private static final String CHOOSING = "0f000000-0000-4000-8000-000000000005";
    private static final String MINJI = "a1000000-0000-4000-8000-000000000002";
    private static final String STALE_RUN = "50000000-0000-4000-8000-0000000000ee";
    private static final String STALE_CANDIDATE = "cd000000-0000-4000-8000-0000000000ee";

    /** 옛 칸 한 줄 — 근무·포지션은 규칙 안의 열쇠. */
    private static final String OLD_CELL =
            "a.roster_id::text AS roster, a.user_id::text AS user_id, a.work_date::text AS day,"
                    + " a.shift_id AS shift, a.position_id AS position, a.origin, a.waived, a.forced, a.schedule_id::text AS schedule,"
                    + " a.swap_id::text AS swap";

    /** 새 칸 한 줄 — 같은 모양. */
    private static String newCell(String table, String schedule) {
        return "SELECT c.roster_id::text AS roster, c.member_id::text AS user_id, c.work_date::text AS day, st.rule_id AS shift,"
                + " rp.rule_id AS position, c.origin, c.waived, c.forced, " + schedule + " AS schedule,"
                + " c.swap_id::text AS swap FROM " + table + " c JOIN shift_types st ON st.id = c.shift_type_id"
                + " LEFT JOIN roster_positions rp ON rp.id = c.position_id";
    }

    private static final String ORDER = " ORDER BY 1, 2, 3, 4";

    private static JdbcTemplate jdbc;
    private static List<Map<String, Object>> publishedBefore;
    private static List<Map<String, Object>> draftBefore;
    private static List<Map<String, Object>> linksBefore;
    private static Set<String> publishedSchedulesBefore;
    private static List<Map<String, Object>> candidateCellsBefore;
    private static List<Map<String, Object>> undoCellsBefore;
    private static List<Map<String, Object>> shortagesBefore;
    private static List<Map<String, Object>> requestDaysBefore;
    private static Map<String, String> rehearsalBefore;
    private static String cafeDraftFingerprint;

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
        cafeDraftFingerprint = oldFingerprint(oldWorkingDraft(CAFE));
        jdbc.execute(extraShapes(cafeDraftFingerprint));

        publishedBefore = jdbc.queryForList("SELECT " + OLD_CELL + " FROM roster_assignments a"
                + " JOIN rosters r ON r.id = a.roster_id WHERE r.published_revision > 0 AND a.revision = r.published_revision"
                + ORDER);
        draftBefore = jdbc.queryForList("SELECT " + OLD_CELL.replace("a.schedule_id::text", "NULL::text")
                + " FROM roster_assignments a JOIN rosters r ON r.id = a.roster_id WHERE a.revision = r.published_revision + 1"
                + ORDER);
        // 일정 → 근무 표시가 고르던 줄(지금 코드의 shiftsOfSchedules: 게시 차수 이하에서 가장 최근 차수).
        linksBefore = jdbc.queryForList("SELECT * FROM (SELECT DISTINCT ON (a.schedule_id) " + OLD_CELL
                + " FROM roster_assignments a JOIN rosters r ON r.id = a.roster_id"
                + " WHERE a.schedule_id IS NOT NULL AND a.revision <= r.published_revision"
                + " ORDER BY a.schedule_id, a.revision DESC) x ORDER BY schedule");
        publishedSchedulesBefore = Set.copyOf(jdbc.queryForList(
                "SELECT a.schedule_id::text FROM roster_assignments a JOIN rosters r ON r.id = a.roster_id"
                        + " WHERE a.schedule_id IS NOT NULL AND a.revision = r.published_revision",
                String.class));
        candidateCellsBefore = jdbc.queryForList(
                """
                SELECT d.id::text AS candidate, (e.o - 1)::int AS n, e.c ->> 'userId' AS user_id, e.c ->> 'date' AS day,
                       e.c ->> 'shiftId' AS shift, e.c ->> 'positionId' AS position
                  FROM roster_candidates d, jsonb_array_elements(d.assignments) WITH ORDINALITY e(c, o) ORDER BY 1, 2
                """);
        undoCellsBefore = jdbc.queryForList(
                """
                SELECT d.id::text AS candidate, (e.o - 1)::int AS n, e.c ->> 'userId' AS user_id, e.c ->> 'date' AS day,
                       e.c ->> 'shiftId' AS shift, e.c ->> 'positionId' AS position, e.c ->> 'origin' AS origin,
                       (e.c -> 'waived')::boolean AS waived, (e.c -> 'forced')::boolean AS forced
                  FROM roster_candidates d, jsonb_array_elements(d.previous_assignments) WITH ORDINALITY e(c, o)
                 WHERE jsonb_typeof(d.previous_assignments) = 'array' ORDER BY 1, 2
                """);
        shortagesBefore = jdbc.queryForList(
                """
                SELECT s.id::text AS run, (e.o - 1)::int AS n, e.c ->> 'date' AS day, e.c ->> 'shiftId' AS shift,
                       e.c ->> 'positionId' AS position, (e.c ->> 'needed')::int AS needed, (e.c ->> 'available')::int AS available,
                       (SELECT string_agg(u, ',' ORDER BY k) FROM jsonb_array_elements_text(e.c -> 'unavailableUserIds')
                               WITH ORDINALITY v(u, k)) AS people
                  FROM roster_solve_runs s, jsonb_array_elements(s.shortages) WITH ORDINALITY e(c, o)
                 WHERE jsonb_typeof(s.shortages) = 'array' ORDER BY 1, 2
                """);
        requestDaysBefore = jdbc.queryForList(
                "SELECT id::text AS id, deleted_at IS NULL AS kept FROM roster_request_days ORDER BY id");
        rehearsalBefore = rehearsalCounts("counts.sql");

        migrate(MigrationVersion.LATEST);
    }

    /**
     * 고정 데이터에 없는 모양 — 빈 칸 채우기 50..02와 그 대안 cd..02의 지문을 지금 다듬기의 진짜 지문으로(고정 데이터는 가짜 지문이다), 지문이 틀린
     * 빈 칸 채우기 하나(50..ee/cd..ee), 계산의 부족 칸(포지션 있는 칸·없는 칸, "안 돼요"를 낸 사람 둘·없음).
     */
    private static String extraShapes(String fingerprint) {
        return "UPDATE roster_solve_runs SET draft_hash = '" + fingerprint + "'"
                + " WHERE id = '50000000-0000-4000-8000-000000000002';"
                + " UPDATE roster_candidates SET applied_hash = '" + fingerprint + "'"
                + " WHERE id = 'cd000000-0000-4000-8000-000000000002';"
                + " INSERT INTO roster_solve_runs (id, roster_id, kind, status, outcome, triggered_by, requested_by, keep_manual,"
                + " allow_short_cells, seed_offset, time_limit_seconds, draft_hash, attempts, created_at, queued_at)"
                + " SELECT '" + STALE_RUN
                + "', roster_id, 'FILL', 'DONE', 'FOUND', 'OWNER', requested_by, TRUE, FALSE, 0, 10,"
                + " repeat('d', 64), 1, created_at, queued_at FROM roster_solve_runs WHERE id = '50000000-0000-4000-8000-000000000002';"
                + " INSERT INTO roster_candidates (id, run_id, roster_id, rank, scores, assignments, created_at, chosen_at, applied_at,"
                + " previous_assignments, applied_hash) SELECT '" + STALE_CANDIDATE + "', '" + STALE_RUN
                + "', roster_id, 1,"
                + " scores, assignments, created_at, chosen_at, applied_at, '[]'::jsonb, repeat('e', 64)"
                + " FROM roster_candidates WHERE id = 'cd000000-0000-4000-8000-000000000002';"
                + " UPDATE roster_solve_runs SET shortages = '[{\"date\":\"2026-12-02\",\"shiftId\":\"close\",\"positionId\":"
                + "\"cashier\",\"needed\":2,\"available\":0,\"unavailableUserIds\":[\"" + MINJI
                + "\",\"a1000000-0000-4000-8000-000000000003\"]},"
                + "{\"date\":\"2026-12-03\",\"shiftId\":\"night\",\"positionId\":null,\"needed\":1,\"available\":0,"
                + "\"unavailableUserIds\":[]}]' WHERE id = '50000000-0000-4000-8000-000000000001'";
    }

    @Test
    void publishedCellsAreTheOldPublishedRevisionRowByRow() {
        List<Map<String, Object>> after = jdbc.queryForList(
                newCell("roster_cells", "c.schedule_id::text") + " WHERE c.retired_at IS NULL" + ORDER);

        assertThat(after).isEqualTo(publishedBefore).isNotEmpty();
        assertThat(after).extracting(row -> row.get("roster")).containsOnly(CAFE);
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM roster_cells WHERE roster_id IN (?::uuid, ?::uuid, ?::uuid, ?::uuid)",
                        Long.class,
                        REQUESTS,
                        DELETED,
                        UNPUBLISHED,
                        CHOOSING))
                .as("게시된 적 없는 근무표(지운 것·미게시·신청 중·대안 고르는 중)는 게시본이 없다")
                .isZero();
        assertThat(jdbc.queryForList(
                        "SELECT id::text FROM roster_cells WHERE retired_at IS NULL AND roster_id = ?::uuid ORDER BY 1",
                        String.class,
                        CAFE))
                .as("칸 id는 옛 게시 차수(3)의 줄 id 그대로")
                .allSatisfy(id -> assertThat(id).startsWith("0a000000-0000-4000-8000-0000000003"));
    }

    @Test
    void draftCellsAreTheNextRevisionWithTheirSwapMarksIncludingTheDeletedRoster() {
        List<Map<String, Object>> after = jdbc.queryForList(newCell("roster_draft_cells", "NULL::text") + ORDER);

        assertThat(after).isEqualTo(draftBefore);
        assertThat(after)
                .extracting(row -> row.get("roster"))
                .as("게시된 근무표의 다듬기(게시 + 1), 지운 근무표·미게시 근무표의 다듬기(차수 1)")
                .contains(CAFE, DELETED, UNPUBLISHED);
        assertThat(after)
                .filteredOn(row -> row.get("swap") != null)
                .extracting(row -> row.get("swap"))
                .as("바뀐 칸 표시가 다듬기에도 남는다 — 다시 게시해도 테두리가 남는다")
                .containsExactly("5e000000-0000-4000-8000-000000000001");
    }

    @Test
    void everyLinkedScheduleHasExactlyOneCellAndTheThreePublishExceptionsStayLinked() {
        List<Map<String, Object>> after = jdbc.queryForList(
                newCell("roster_cells", "c.schedule_id::text") + " WHERE c.schedule_id IS NOT NULL ORDER BY schedule");

        assertThat(after).as("일정마다 그것을 이은 가장 최근 차수의 칸").isEqualTo(linksBefore).hasSize(9);
        Map<String, Boolean> retired = new LinkedHashMap<>();
        jdbc.query(
                "SELECT schedule_id::text AS s, retired_at IS NOT NULL AS r FROM roster_cells WHERE schedule_id IS NOT NULL",
                rs -> {
                    retired.put(rs.getString("s"), rs.getBoolean("r"));
                });
        retired.forEach((schedule, isRetired) -> assertThat(isRetired)
                .as("게시본에 없던 일정은 빠진 칸 — " + schedule)
                .isEqualTo(!publishedSchedulesBefore.contains(schedule)));

        assertThat(retired)
                .as("① 지난날 칸(민지 D-5)은 지금 칸이 일정을 그대로 잇는다")
                .containsEntry("5c000000-0000-4000-8000-000000000501", false)
                .as("② 지난날의 바뀐 칸(서연 D-3)과 ③ 떠난 멤버의 이미 시작한 근무(준호 D-1 야간)는 빠진 칸이 일정을 계속 가리킨다")
                .containsEntry("5c000000-0000-4000-8000-000000000502", true)
                .containsEntry("5c000000-0000-4000-8000-000000000504", true);
        assertThat(jdbc.queryForList(
                        "SELECT id::text FROM schedules WHERE id IN ('5c000000-0000-4000-8000-000000000501',"
                                + " '5c000000-0000-4000-8000-000000000502', '5c000000-0000-4000-8000-000000000504')"
                                + " AND deleted_at IS NULL",
                        String.class))
                .as("세 일정은 살아 있다")
                .hasSize(3);
        assertThat(jdbc.queryForObject(
                        """
                        SELECT COUNT(*) FROM roster_cells c
                         WHERE c.retired_at IS NULL AND c.roster_id = ?::uuid AND c.work_date = (
                               SELECT work_date FROM roster_cells WHERE schedule_id = '5c000000-0000-4000-8000-000000000502')
                           AND c.schedule_id IS NULL AND c.member_id = 'a1000000-0000-4000-8000-000000000001'
                        """,
                        Long.class,
                        CAFE))
                .as("② 그날의 지금 칸(지수)은 일정을 잇지 않는다")
                .isEqualTo(1L);
    }

    @Test
    void theShiftOfEverySchedulePointsToTheSameCellAsTheOldQuery() {
        JdbcRosters rosters = rosters();
        List<UUID> scheduleIds = linksBefore.stream()
                .map(row -> UUID.fromString((String) row.get("schedule")))
                .toList();

        Map<UUID, ScheduledShift> shifts = rosters.shiftsOfSchedules(scheduleIds);

        assertThat(shifts.keySet()).containsExactlyInAnyOrderElementsOf(scheduleIds);
        for (Map<String, Object> link : linksBefore) {
            ScheduledShift shift = shifts.get(UUID.fromString((String) link.get("schedule")));
            assertThat(shift.rosterId().toString()).isEqualTo(link.get("roster"));
            assertThat(shift.userId().toString()).isEqualTo(link.get("user_id"));
            assertThat(shift.date().toString()).isEqualTo(link.get("day"));
            assertThat(shift.shift().id()).isEqualTo(link.get("shift"));
            assertThat(shift.position() == null ? null : shift.position().id()).isEqualTo(link.get("position"));
        }
    }

    @Test
    void candidateUndoAndShortageCellsAreTheirJsonInOrder() {
        String keys =
                " JOIN shift_types st ON st.id = c.shift_type_id LEFT JOIN roster_positions rp ON rp.id = c.position_id";
        assertThat(jdbc.queryForList(
                        "SELECT c.candidate_id::text AS candidate, c.sort_order::int AS n, c.member_id::text AS user_id,"
                                + " c.work_date::text AS day, st.rule_id AS shift, rp.rule_id AS position FROM roster_candidate_cells c"
                                + keys + " ORDER BY 1, 2"))
                .isEqualTo(candidateCellsBefore)
                .isNotEmpty();
        assertThat(jdbc.queryForList(
                        "SELECT c.candidate_id::text AS candidate, c.sort_order::int AS n, c.member_id::text AS user_id,"
                                + " c.work_date::text AS day, st.rule_id AS shift, rp.rule_id AS position, c.origin, c.waived, c.forced"
                                + " FROM roster_draft_undo_cells c" + keys + " ORDER BY 1, 2"))
                .isEqualTo(undoCellsBefore)
                .isNotEmpty();
        assertThat(jdbc.queryForList(
                        "SELECT c.run_id::text AS run, c.sort_order::int AS n, c.work_date::text AS day, st.rule_id AS shift,"
                                + " rp.rule_id AS position, c.needed, c.available,"
                                + " (SELECT string_agg(u.member_id::text, ',' ORDER BY u.sort_order) FROM roster_solve_shortage_users u"
                                + " WHERE u.run_id = c.run_id AND u.shortage_order = c.sort_order) AS people"
                                + " FROM roster_solve_shortages c" + keys + " ORDER BY 1, 2"))
                .isEqualTo(shortagesBefore)
                .hasSize(2);
        assertThat(jdbc.queryForObject(
                        "SELECT applied_at IS NOT NULL FROM roster_candidates WHERE id = ?::uuid",
                        Boolean.class,
                        STALE_CANDIDATE))
                .as("빈 다듬기에 적용했던 대안(빈 사진)도 적용한 대안으로 남는다")
                .isTrue();
    }

    @Test
    void runsAndCandidatesReadBackThroughTheRepository() {
        JdbcRosterSolveRuns runs = new JdbcRosterSolveRuns(new NamedParameterJdbcTemplate(jdbc));

        assertThat(runs.candidates(UUID.fromString("50000000-0000-4000-8000-000000000003")))
                .extracting(candidate -> candidate.rosterId().toString())
                .as("대안의 근무표는 계산을 거쳐 읽는다(부모 복사 칸을 지웠다)")
                .containsExactly(CHOOSING, CHOOSING);
        long undoCells = undoCellsBefore.stream()
                .filter(row -> row.get("candidate").equals("cd000000-0000-4000-8000-000000000002"))
                .count();
        assertThat(runs.candidate(UUID.fromString("cd000000-0000-4000-8000-000000000002"))
                        .orElseThrow()
                        .previous())
                .hasSize((int) undoCells)
                .isNotEmpty();
        assertThat(runs.candidate(UUID.fromString(STALE_CANDIDATE))
                        .orElseThrow()
                        .previous())
                .as("빈 다듬기에 적용한 대안의 사진은 null이 아니라 빈 목록이다")
                .isEmpty();
        assertThat(runs.find(UUID.fromString("50000000-0000-4000-8000-000000000001"))
                        .orElseThrow()
                        .shortages())
                .extracting(shortage -> shortage.shiftId() + "/" + shortage.positionId() + "/"
                        + shortage.unavailableMemberIds().size())
                .containsExactly("close/cashier/2", "night/null/0");
    }

    /**
     * 지문 → 번호: 계산·대안의 지문이 옮기기 직전 다듬기의 지문(지금 코드 SolveProblems.fingerprint와 같은 글)과 같으면 0(옮긴 뒤 다듬기 번호),
     * 다르면 비운다. 같은 다듬기를 Java로 센 지문을 넣었으니, 0이 됐다는 것은 마이그레이션의 SQL 지문이 Java 지문과 글자까지 같다는 뜻이다.
     */
    @Test
    void aFingerprintThatMatchesTheDraftBecomesTheDraftVersionAndAStaleOneIsCleared() {
        assertThat(jdbc.queryForObject("SELECT draft_version FROM rosters WHERE id = ?::uuid", Integer.class, CAFE))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT draft_version FROM roster_solve_runs WHERE id = '50000000-0000-4000-8000-000000000002'",
                        Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT applied_version FROM roster_candidates WHERE id = 'cd000000-0000-4000-8000-000000000002'",
                        Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT draft_version FROM roster_solve_runs WHERE id = ?::uuid", Integer.class, STALE_RUN))
                .as("지문이 다르면(그사이 다듬기가 바뀌었다) 번호가 없다 — 적용·되돌리기는 지금처럼 막힌다")
                .isNull();
        assertThat(jdbc.queryForObject(
                        "SELECT applied_version FROM roster_candidates WHERE id = ?::uuid",
                        Integer.class,
                        STALE_CANDIDATE))
                .isNull();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM roster_solve_runs WHERE kind <> 'FILL' AND draft_version IS NOT NULL",
                        Long.class))
                .isZero();
        assertThat(cafeDraftFingerprint).hasSize(64);
    }

    @Test
    void reSentRequestDaysKeepOnlyTheLatest() {
        List<String> kept = requestDaysBefore.stream()
                .filter(row -> Boolean.TRUE.equals(row.get("kept")))
                .map(row -> (String) row.get("id"))
                .toList();
        assertThat(requestDaysBefore).as("고정 데이터에 다시 보낸 앞 줄이 있다").hasSizeGreaterThan(kept.size());

        assertThat(jdbc.queryForList("SELECT id::text FROM roster_request_days ORDER BY id", String.class))
                .isEqualTo(kept);
        assertThatThrownBy(() -> jdbc.update(
                        "INSERT INTO roster_request_days (id, roster_id, member_id, work_date, kind, created_at)"
                                + " SELECT gen_random_uuid(), roster_id, member_id, work_date, 'OFF_WISH', now() FROM roster_request_days"
                                + " WHERE id = '4d000000-0000-4000-8000-000000000002'"))
                .as("사람 × 날 하나")
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void swapRecordsSurviveAPurgeAndStatusIsBoundToThePublishedRevision() {
        assertThat(jdbc.queryForList(
                        """
                        SELECT kcu.column_name || ' ' || rc.delete_rule FROM information_schema.referential_constraints rc
                          JOIN information_schema.key_column_usage kcu ON kcu.constraint_name = rc.constraint_name
                         WHERE kcu.table_name = 'roster_swaps' AND kcu.column_name IN ('requester_id', 'target_id')
                         ORDER BY 1
                        """,
                        String.class))
                .containsExactly("requester_id SET NULL", "target_id SET NULL");
        assertThat(jdbc.queryForObject(
                        "SELECT is_nullable FROM information_schema.columns WHERE table_name = 'roster_swaps'"
                                + " AND column_name = 'requester_id'",
                        String.class))
                .isEqualTo("YES");
        assertThatThrownBy(() -> jdbc.update("UPDATE rosters SET status = 'EDITING' WHERE id = ?::uuid", CAFE))
                .as("게시된 근무표는 PUBLISHED")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE rosters SET status = 'PUBLISHED' WHERE id = ?::uuid", UNPUBLISHED))
                .as("게시 번호 없이 PUBLISHED가 될 수 없다")
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void oldTablesAndColumnsAreGone() {
        assertThat(jdbc.queryForObject("SELECT to_regclass('roster_assignments') IS NULL", Boolean.class))
                .isTrue();
        assertThat(jdbc.queryForList(
                        """
                        SELECT table_name || '.' || column_name FROM information_schema.columns
                         WHERE (table_name = 'roster_swap_cells' AND column_name IN ('is_open', 'roster_id'))
                            OR (table_name = 'roster_candidates'
                                AND column_name IN ('roster_id', 'assignments', 'previous_assignments', 'applied_hash'))
                            OR (table_name = 'roster_solve_runs' AND column_name IN ('draft_hash', 'shortages'))
                            OR (table_name = 'roster_request_days' AND column_name = 'deleted_at')
                        """,
                        String.class))
                .isEmpty();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM information_schema.columns WHERE table_name = 'schedules' AND column_name = 'roster_id'",
                        Long.class))
                .as("일정의 roster_id는 PR-C가 지웠다(근무표 일정은 게시본 칸이 가리킨다)")
                .isZero();
    }

    @Test
    void childTablesStayInsideTheirParentRosterThroughTheCheck() {
        ProdShapeChecks.Check check = ProdShapeChecks.all().stream()
                .filter(found -> found.name().equals("roster_shift_and_position_ids_known"))
                .findFirst()
                .orElseThrow();
        assertThat(jdbc.queryForObject(check.countSql(), Long.class)).isZero();

        TransactionTemplate transaction =
                new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        Long broken = transaction.execute(status -> {
            status.setRollbackOnly();
            jdbc.update(
                    "UPDATE roster_candidate_cells SET shift_type_id = (SELECT id FROM shift_types WHERE roster_id = ?::uuid"
                            + " AND rule_id = 'open') WHERE candidate_id = 'cd000000-0000-4000-8000-000000000003' AND sort_order = 0",
                    REQUESTS);
            return jdbc.queryForObject(check.countSql(), Long.class);
        });
        assertThat(broken).as("외래 키는 id만 건다 — 다른 근무표의 근무는 점검이 잡는다").isEqualTo(1L);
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
        assertThat(matched.keySet()).anyMatch(name -> name.startsWith("published cells"));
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

    // ---- 옛 코드의 다듬기 지문(SolveProblems.fingerprint, PR-B에서 지움)과 같은 글 ----

    /** 지금 근무할 멤버(떠나지 않은)의 다듬기 칸 — QueueRosterSolve.workingCells와 같다. */
    private static List<RosterAssignment> oldWorkingDraft(String rosterId) {
        return jdbc.query(
                """
                SELECT a.user_id, a.work_date, a.shift_id, a.position_id, a.origin, a.waived, a.forced
                  FROM roster_assignments a
                  JOIN rosters r ON r.id = a.roster_id AND a.revision = r.published_revision + 1
                  JOIN roster_members m ON m.roster_id = a.roster_id AND m.user_id = a.user_id AND m.left_at IS NULL
                 WHERE a.roster_id = ?::uuid
                """,
                (rs, i) -> new RosterAssignment(
                        rs.getObject("user_id", UUID.class),
                        rs.getObject("work_date", LocalDate.class),
                        rs.getString("shift_id"),
                        rs.getString("position_id"),
                        AssignmentOrigin.valueOf(rs.getString("origin")),
                        rs.getBoolean("waived"),
                        rs.getBoolean("forced")),
                rosterId);
    }

    private static String oldFingerprint(List<RosterAssignment> cells) {
        String text = cells.stream()
                .sorted(Comparator.comparing(RosterAssignment::date)
                        .thenComparing(RosterAssignment::memberId)
                        .thenComparing(RosterAssignment::shiftId))
                .map(cell ->
                        "" + cell.memberId() + cell.date() + cell.shiftId() + Objects.toString(cell.positionId(), "")
                                + cell.origin() + cell.waived() + cell.forced() + "\n")
                .collect(Collectors.joining());
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static JdbcRosters rosters() {
        TransactionTemplate transactions =
                new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        return new JdbcRosters(new NamedParameterJdbcTemplate(jdbc), transactions, ProdShapeWorld.testCipher());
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
