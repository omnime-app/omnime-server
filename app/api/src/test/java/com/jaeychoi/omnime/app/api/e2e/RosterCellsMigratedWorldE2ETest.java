package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.assistant.AgentModel;
import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionGateway;
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;
import com.jaeychoi.omnime.infrastructure.persistence.BlankPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.ProdShapeChecks;
import com.jaeychoi.omnime.infrastructure.persistence.ProdShapeWorld;

/**
 * 재설계 PR-B로 옮긴 운영 모양 세계에서 근무표를 고치는 길을 실제 HTTP로 다 돌린다(L1의 "옮긴 뒤 쓰기"). 세계는 응답 대조와 같은 길로 만든다
 * ({@link ProdShapeWorld#loadAtBaselineThenMigrate} — 기준 버전까지 → 고정 데이터 → 끝까지). 차례대로: 다시 게시 → 근무 바꾸기 반영(맞바꾸기 수락·
 * 승인) → 게시본 칸 바로 고치기(Omni의 말로 칸 고치기와 같은 길) → 멤버 빼기 + 다시 게시 → 대안 고르기 → 빈 칸 채우기 적용·되돌리기.
 *
 * <p>걸음마다 본다: 게시 예외 셋의 일정(501 지난날 그대로·502 지난날의 바뀐 칸·504 떠난 멤버의 이미 시작한 근무)이 잘못 지워지지 않고 근무 표시가
 * 남는다, 일정 하나는 칸 하나(빠진 칸 포함)이고 살아 있는 근무표 일정은 모두 칸이 있다, 점검 조회문이 0줄이다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(RosterCellsMigratedWorldE2ETest.NoOutsideAi.class)
class RosterCellsMigratedWorldE2ETest {

    private static final BlankPostgres POSTGRES = new BlankPostgres();
    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);

    private static final LocalDate TODAY = ProdShapeWorld.today();
    private static final String CAFE = "0f000000-0000-4000-8000-000000000001";
    private static final String CHOOSING = "0f000000-0000-4000-8000-000000000005";
    private static final UUID JISU = UUID.fromString("a1000000-0000-4000-8000-000000000001");
    private static final UUID MINJI = UUID.fromString("a1000000-0000-4000-8000-000000000002");
    private static final UUID SEOYEON = UUID.fromString("a1000000-0000-4000-8000-000000000003");
    private static final UUID JUNHO = UUID.fromString("a1000000-0000-4000-8000-000000000004");
    private static final UUID DOYUN = UUID.fromString("a1000000-0000-4000-8000-000000000006");
    private static final String PAST_KEPT = "5c000000-0000-4000-8000-000000000501";
    private static final String PAST_CHANGED = "5c000000-0000-4000-8000-000000000502";
    private static final String LEFT_STARTED = "5c000000-0000-4000-8000-000000000504";

    static {
        POSTGRES.start();
        REDIS.start();
        ProdShapeWorld.loadAtBaselineThenMigrate(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword(), TODAY);
    }

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }

    /** 바깥 AI를 부르면 시험이 멈춘다 — 이 시험은 근무표 쓰기만 본다. */
    @TestConfiguration
    static class NoOutsideAi {

        @Bean
        @Primary
        AgentModel refusingAgentModel() {
            return request -> {
                throw new IllegalStateException("this test must not call the agent model");
            };
        }

        @Bean
        @Primary
        DecisionGateway refusingDecisionGateway() {
            return request -> {
                throw new IllegalStateException("this test must not call the decision model");
            };
        }

        @Bean
        @Primary
        EmbeddingGateway refusingEmbeddingGateway() {
            return new EmbeddingGateway() {
                @Override
                public String model() {
                    return "refusing";
                }

                @Override
                public List<List<Float>> embedAll(
                        List<String> texts, com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingRole role) {
                    throw new IllegalStateException("this test must not embed");
                }
            };
        }
    }

    @Autowired
    private TestRestTemplate http;

    @Autowired
    private TokenIssuer tokens;

    @Autowired
    private JdbcTemplate jdbc;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void everyRosterWritePathAfterTheMigrationKeepsTheThreePublishExceptions() throws Exception {
        theWorldHolds("옮긴 직후");

        // ---- 1. 다시 게시: 다듬기(빈 칸 채우기로 들어간 지수 D+6 오픈)가 게시본이 된다.
        JsonNode republished = publish(CAFE);
        assertThat(republished.get("createdShifts").asInt())
                .as("새 칸 하나만 일정을 만든다")
                .isEqualTo(1);
        assertThat(republished.get("removedShifts").asInt()).isZero();
        assertThat(liveCells(CAFE)).as("게시본 = 다듬기").isEqualTo(draftCells(CAFE));
        assertThat(cellIdOf(PAST_KEPT))
                .as("그대로인 칸은 줄을 고친다 — 칸 id 그대로(옛 게시 차수 3의 줄)")
                .isEqualTo("0a000000-0000-4000-8000-000000000301");
        assertThat(jdbc.queryForObject(
                        "SELECT swap_id::text FROM roster_cells WHERE schedule_id = '5c000000-0000-4000-8000-000000000508'",
                        String.class))
                .as("다시 게시해도 바뀐 칸 표시가 남는다")
                .isEqualTo("5e000000-0000-4000-8000-000000000001");
        theWorldHolds("다시 게시 뒤");

        // ---- 2. 근무 바꾸기 반영: 서연 D+4 오픈(507) ↔ 민지 D+5 야간(509). 민지 수락 → 모임장 승인.
        String swap = "5e000000-0000-4000-8000-000000000002";
        ok(send(MINJI, HttpMethod.POST, "/v1/roster-swaps/" + swap + "/accept", "{}"));
        ok(send(JISU, HttpMethod.POST, "/v1/roster-swaps/" + swap + "/approve", "{}"));
        assertThat(jdbc.queryForObject("SELECT status FROM roster_swaps WHERE id = ?::uuid", String.class, swap))
                .isEqualTo("APPLIED");
        for (String gone : List.of("5c000000-0000-4000-8000-000000000507", "5c000000-0000-4000-8000-000000000509")) {
            assertThat(jdbc.queryForObject(
                            "SELECT retired_at IS NOT NULL FROM roster_cells WHERE schedule_id = ?::uuid",
                            Boolean.class,
                            gone))
                    .as("바뀐 두 칸의 옛 일정은 지워지고 옛 칸은 빠진 칸으로 남아 계속 가리킨다 — " + gone)
                    .isTrue();
            assertThat(deletedVia(gone)).isEqualTo("ROSTER");
        }
        assertThat(jdbc.queryForList(
                        "SELECT ma.user_id::text FROM roster_cells c JOIN schedules s ON s.id = c.schedule_id"
                                + " JOIN roster_member_accounts ma ON ma.roster_id = c.roster_id AND ma.member_id = c.member_id"
                                + " WHERE c.roster_id = ?::uuid AND c.retired_at IS NULL AND c.swap_id = ?::uuid"
                                + " AND s.deleted_at IS NULL ORDER BY c.work_date",
                        String.class,
                        CAFE,
                        swap))
                .as("들어온 칸 둘은 새 일정을 잇고 바뀐 칸 표시를 든다")
                .containsExactly(MINJI.toString(), SEOYEON.toString());
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM roster_draft_cells WHERE roster_id = ?::uuid AND swap_id = ?::uuid",
                        Long.class,
                        CAFE,
                        swap))
                .as("모임장의 다듬기에도 같은 바꿈이 얹힌다(바뀐 칸 표시 포함)")
                .isEqualTo(2L);
        theWorldHolds("근무 바꾸기 반영 뒤");

        // ---- 3. 게시본 칸 바로 고치기(말로 칸 고치기와 같은 PublishRoster.applyEdit 길): 도윤 D+7 오픈을 넣는다.
        LocalDate d7 = TODAY.plusDays(7);
        ResponseEntity<String> edited = send(
                JISU,
                HttpMethod.POST,
                "/v1/rosters/" + CAFE + "/published-cells",
                "{\"removed\":[],\"added\":[{\"userId\":\"" + DOYUN + "\",\"date\":\"" + d7
                        + "\",\"shiftId\":\"open\",\"positionId\":\"barista\"}],\"forced\":true}");
        ok(edited);
        String doyunShift = jdbc.queryForObject(
                "SELECT c.schedule_id::text FROM roster_cells c JOIN roster_member_accounts ma ON ma.roster_id = c.roster_id AND ma.member_id = c.member_id"
                        + " WHERE c.roster_id = ?::uuid AND ma.user_id = ? AND c.work_date = ? AND c.retired_at IS NULL",
                String.class,
                CAFE,
                DOYUN,
                d7);
        assertThat(doyunShift).isNotNull();
        assertThat(shiftCode(DOYUN, doyunShift)).isEqualTo("D");
        theWorldHolds("칸 고치기 뒤");

        // ---- 4. 멤버 빼기 + 다시 게시: 민지를 오늘부터 뺀다. 지난날(501)은 이미 일했다 — 남는다. 앞으로 근무(바꿈으로 받은 D+4)는 지운다.
        String minjiFuture = jdbc.queryForObject(
                "SELECT c.schedule_id::text FROM roster_cells c JOIN roster_member_accounts ma ON ma.roster_id = c.roster_id AND ma.member_id = c.member_id"
                        + " WHERE c.roster_id = ?::uuid AND ma.user_id = ? AND c.retired_at IS NULL"
                        + " AND c.work_date > ? AND c.schedule_id IS NOT NULL ORDER BY c.work_date LIMIT 1",
                String.class,
                CAFE,
                MINJI,
                TODAY);
        assertThat(send(JISU, HttpMethod.DELETE, "/v1/rosters/" + CAFE + "/members/" + MINJI, null)
                        .getStatusCode()
                        .is2xxSuccessful())
                .isTrue();
        publish(CAFE);
        assertThat(deletedVia(minjiFuture)).as("빠진 멤버의 앞으로 근무는 지운다").isEqualTo("ROSTER");
        assertThat(jdbc.queryForObject(
                        "SELECT retired_at IS NOT NULL FROM roster_cells WHERE schedule_id = ?::uuid",
                        Boolean.class,
                        minjiFuture))
                .isTrue();
        assertThat(cellIdOf(PAST_KEPT)).isEqualTo("0a000000-0000-4000-8000-000000000301");
        theWorldHolds("멤버 빼기·다시 게시 뒤");

        // ---- 5. 대안 고르기(0f..05, CHOOSING): 다듬기가 대안의 칸 그대로가 된다(표에서 읽은 대안 칸).
        ok(send(
                JISU,
                HttpMethod.POST,
                "/v1/rosters/" + CHOOSING + "/candidates/cd000000-0000-4000-8000-000000000003/choose",
                "{}"));
        assertThat(draftCells(CHOOSING))
                .containsExactlyInAnyOrder(
                        JISU + " " + TODAY.plusDays(60) + " open barista SOLVER",
                        SEOYEON + " " + TODAY.plusDays(61) + " close cashier SOLVER");
        assertThat(jdbc.queryForObject("SELECT status FROM rosters WHERE id = ?::uuid", String.class, CHOOSING))
                .isEqualTo("EDITING");
        theWorldHolds("대안 고르기 뒤");

        // ---- 6. 빈 칸 채우기: 옮긴 대안(cd..02)은 지문이 가짜라 옮기기 전처럼 되돌릴 수 없다. 새로 계산한 채우기는 적용하고 되돌린다.
        ResponseEntity<String> migratedUndo = send(
                JISU,
                HttpMethod.POST,
                "/v1/rosters/" + CAFE + "/candidates/cd000000-0000-4000-8000-000000000002/undo-fill",
                "{}");
        assertThat(migratedUndo.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(json.readTree(migratedUndo.getBody()).get("code").asText()).isEqualTo("ROSTER_FILL_NOT_UNDOABLE");

        List<String> before = draftCells(CAFE);
        String fill = freshFill(CAFE, SEOYEON, TODAY.plusDays(7), "close", "cashier");
        ok(send(JISU, HttpMethod.POST, "/v1/rosters/" + CAFE + "/candidates/" + fill + "/apply-fill", "{}"));
        assertThat(draftCells(CAFE))
                .as("채운 칸이 다듬기에 들어간다")
                .contains(SEOYEON + " " + TODAY.plusDays(7) + " close cashier SOLVER")
                .hasSize(before.size() + 1);
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM roster_draft_undo_cells WHERE candidate_id = ?::uuid", Long.class, fill))
                .as("되돌리기 사진은 표에 칸마다 한 줄")
                .isEqualTo((long) workingDraftCells(CAFE, before));
        ok(send(JISU, HttpMethod.POST, "/v1/rosters/" + CAFE + "/candidates/" + fill + "/undo-fill", "{}"));
        assertThat(draftCells(CAFE)).as("되돌리면 적용 전 다듬기").isEqualTo(before);
        theWorldHolds("빈 칸 채우기 적용·되돌리기 뒤");
    }

    // ---- 걸음마다 보는 것 ----

    private void theWorldHolds(String when) throws Exception {
        for (Map.Entry<String, UUID> exception : Map.of(
                        PAST_KEPT, MINJI,
                        PAST_CHANGED, SEOYEON,
                        LEFT_STARTED, JUNHO)
                .entrySet()) {
            assertThat(deletedVia(exception.getKey()))
                    .as(when + ": 게시 예외의 일정은 지워지지 않는다 — " + exception.getKey())
                    .isNull();
            assertThat(shiftCode(exception.getValue(), exception.getKey()))
                    .as(when + ": 근무 표시가 남는다 — " + exception.getKey())
                    .isNotBlank();
        }
        assertThat(jdbc.queryForList(
                        "SELECT s.id::text FROM schedules s JOIN team_schedules t ON t.schedule_id = s.id"
                                + " WHERE t.kind = 'SHIFT' AND s.deleted_at IS NULL"
                                + " AND (SELECT COUNT(*) FROM roster_cells c WHERE c.schedule_id = s.id) <> 1",
                        String.class))
                .as(when + ": 살아 있는 근무표 일정은 칸이 정확히 하나")
                .isEmpty();
        List<String> broken = new ArrayList<>();
        for (ProdShapeChecks.Check check : ProdShapeChecks.all()) {
            Long rows = jdbc.queryForObject(check.countSql(), Long.class);
            if (rows != null && rows > 0) {
                broken.add(check.name() + " → " + rows);
            }
        }
        assertThat(broken).as(when + ": 점검 조회문").isEmpty();
    }

    private String shiftCode(UUID owner, String scheduleId) throws Exception {
        ResponseEntity<String> found = send(owner, HttpMethod.GET, "/v1/schedules/" + scheduleId, null);
        assertThat(found.getStatusCode()).as(found.getBody()).isEqualTo(HttpStatus.OK);
        return json.readTree(found.getBody()).at("/team/shift/code").asText();
    }

    private String deletedVia(String scheduleId) {
        return jdbc.queryForObject(
                "SELECT CASE WHEN deleted_at IS NULL THEN NULL ELSE COALESCE(deleted_via, '?') END FROM schedules"
                        + " WHERE id = ?::uuid",
                String.class,
                scheduleId);
    }

    private String cellIdOf(String scheduleId) {
        return jdbc.queryForObject(
                "SELECT id::text FROM roster_cells WHERE schedule_id = ?::uuid AND retired_at IS NULL",
                String.class,
                scheduleId);
    }

    private List<String> liveCells(String roster) {
        return cells("roster_cells", roster, " AND c.retired_at IS NULL");
    }

    private List<String> draftCells(String roster) {
        return cells("roster_draft_cells", roster, "");
    }

    private List<String> cells(String table, String roster, String condition) {
        return jdbc.queryForList(
                "SELECT c.member_id || ' ' || c.work_date || ' ' || st.rule_id || ' ' || COALESCE(rp.rule_id, '-') || ' '"
                        + " || c.origin FROM " + table + " c JOIN shift_types st ON st.id = c.shift_type_id"
                        + " LEFT JOIN roster_positions rp ON rp.id = c.position_id WHERE c.roster_id = ?::uuid"
                        + condition
                        + " ORDER BY 1",
                String.class,
                roster);
    }

    /** 다듬기 칸 중 지금 근무할 멤버의 것 — 빈 칸 채우기가 되돌리기용으로 적어 두는 칸. */
    private int workingDraftCells(String roster, List<String> draft) {
        List<String> working = jdbc.queryForList(
                "SELECT member_id::text FROM roster_members WHERE roster_id = ?::uuid AND removed_at IS NULL",
                String.class,
                roster);
        return (int) draft.stream()
                .filter(cell -> working.contains(cell.substring(0, cell.indexOf(' '))))
                .count();
    }

    /**
     * 지금 다듬기 위에서 막 끝난 빈 칸 만들기 계산 하나 — 지금 근무할 멤버의 다듬기 칸 그대로 + 빈 칸 하나. 계산기(워커)는 시험에서 꺼져 있어
     * 끝난 계산을 표에 바로 적는다(옮긴 뒤 스키마의 계산·대안·대안 칸).
     */
    private String freshFill(String roster, UUID user, LocalDate date, String shift, String position) {
        UUID run = UUID.randomUUID();
        UUID candidate = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO roster_solve_runs (id, roster_id, kind, status, outcome, triggered_by, requested_by, keep_manual,
                                               allow_short_cells, seed_offset, time_limit_seconds, draft_version, attempts,
                                               created_at, queued_at, started_at, finished_at)
                SELECT ?, r.id, 'FILL', 'DONE', 'FOUND', 'OWNER', ?, TRUE, FALSE, 0, 10, r.draft_version, 1, now(), now(), now(),
                       now()
                  FROM rosters r WHERE r.id = ?::uuid
                """,
                run,
                JISU,
                roster);
        jdbc.update(
                """
                INSERT INTO roster_candidates (id, run_id, rank, scores, created_at)
                VALUES (?, ?, 1, '{"requestsMetPercent":100,"countSpread":0,"weekendSpread":0,"maxConsecutive":1,
                                   "violations":0}'::jsonb, now())
                """,
                candidate,
                run);
        jdbc.update(
                """
                INSERT INTO roster_candidate_cells (candidate_id, sort_order, member_id, work_date, shift_type_id, position_id)
                SELECT ?, (ROW_NUMBER() OVER (ORDER BY c.work_date, c.member_id, c.shift_type_id))::int - 1, c.member_id,
                       c.work_date, c.shift_type_id, c.position_id
                  FROM roster_draft_cells c
                  JOIN roster_members m ON m.roster_id = c.roster_id AND m.member_id = c.member_id AND m.removed_at IS NULL
                 WHERE c.roster_id = ?::uuid
                """,
                candidate,
                roster);
        jdbc.update(
                """
                INSERT INTO roster_candidate_cells (candidate_id, sort_order, member_id, work_date, shift_type_id, position_id)
                SELECT ?, (SELECT COUNT(*) FROM roster_candidate_cells WHERE candidate_id = ?)::int, ma.member_id, ?, st.id,
                       rp.id
                  FROM shift_types st JOIN roster_positions rp ON rp.roster_id = st.roster_id AND rp.rule_id = ?
                  JOIN roster_member_accounts ma ON ma.roster_id = st.roster_id AND ma.user_id = ?
                 WHERE st.roster_id = ?::uuid AND st.rule_id = ?
                """,
                candidate,
                candidate,
                date,
                position,
                user,
                roster,
                shift);
        return candidate.toString();
    }

    private JsonNode publish(String roster) throws Exception {
        ResponseEntity<String> first = send(JISU, HttpMethod.POST, "/v1/rosters/" + roster + "/publish", "{}");
        if (first.getStatusCode() == HttpStatus.CONFLICT) {
            int open = json.readTree(first.getBody())
                    .get("details")
                    .get(0)
                    .get("openWarnings")
                    .asInt();
            first = send(
                    JISU,
                    HttpMethod.POST,
                    "/v1/rosters/" + roster + "/publish",
                    "{\"confirmedOpenWarnings\":" + open + "}");
        }
        ok(first);
        return json.readTree(first.getBody());
    }

    private static void ok(ResponseEntity<String> response) {
        assertThat(response.getStatusCode().is2xxSuccessful())
                .as(response.getStatusCode() + " " + response.getBody())
                .isTrue();
    }

    private ResponseEntity<String> send(UUID user, HttpMethod method, String path, String body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(tokens.issueAccessToken(user).value());
        if (body != null) {
            headers.setContentType(MediaType.APPLICATION_JSON);
        }
        return http.exchange(path, method, new HttpEntity<>(body, headers), String.class);
    }
}
