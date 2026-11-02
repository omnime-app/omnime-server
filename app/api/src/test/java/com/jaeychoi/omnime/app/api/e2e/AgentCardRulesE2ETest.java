package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.assistant.AgentModelReply;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.domain.interpretation.job.RunInterpretationJob;
import com.jaeychoi.omnime.domain.schedule.lunar.LunarCalendarKind;
import com.jaeychoi.omnime.domain.schedule.lunar.ScheduleLunar;
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;
import com.jaeychoi.omnime.infrastructure.persistence.TeamCleanup;

/**
 * 보장: 정해진 규칙(한도·상태·권한)은 카드를 만들기 전에 코드가 막는다 — 모델이 무엇을 부르든 누르면 실패할 카드는 남지 않고, 모델에게는
 * 까닭 코드가 간다(2026-10-28 점검 B). 모델만 대역이다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(AgentE2EConfig.class)
class AgentCardRulesE2ETest {
    private static final Pattern JOB_ID = Pattern.compile("\"jobId\":\"([^\"]+)\"");
    private static final Pattern ID = Pattern.compile("\"id\":\"([^\"]+)\"");
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        E2EContainers.describeTo(registry);
    }

    @Autowired
    private TestRestTemplate http;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TokenIssuer tokenIssuer;

    @Autowired
    private ReplayingAgentModel model;

    @Autowired
    private RunInterpretationJob runInterpretationJob;

    private final ObjectMapper json = new ObjectMapper();
    private final List<UUID> teams = new ArrayList<>();
    private UUID alice;
    private UUID bob;

    @BeforeEach
    void setUp() {
        model.reset();
        alice = newUser();
        bob = newUser();
    }

    @AfterEach
    void tearDown() {
        teams.forEach(team -> TeamCleanup.delete(jdbc, "id = ?", team));
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", alice, bob);
    }

    @Test
    @DisplayName("모임 수 한도에 닿았으면 모임 만들기 카드를 만들지 않는다")
    void noCreateTeamCardAtTheTeamLimit() {
        for (int i = 0; i < 5; i++) {
            createTeam(alice, "E2E한도" + i);
        }
        teamTurn(alice, "모임 하나 더 만들어 줘", call("propose_create_team", "{\"name\":\"E2E여섯째\"}"));

        assertThat(model.everythingSent()).contains("TEAM_LIMIT");
        assertThat(pendingCards(alice)).isZero();
    }

    @Test
    @DisplayName("끝난 모임은 정보 바꾸기·초대 카드를 만들지 않는다")
    void anEndedGroupGetsNoEditOrInviteCard() {
        UUID team = createTeam(alice, "E2E끝난");
        jdbc.update("UPDATE teams SET status = 'ARCHIVED', archived_at = now() WHERE id = ?", team);
        teamTurn(
                alice,
                "E2E끝난 이름 바꾸고 초대 링크 줘",
                call("propose_edit_team", "{\"team\":\"t1\",\"name\":\"E2E새이름\"}"),
                call("propose_team_invite", "{\"team\":\"t1\"}"));

        assertThat(model.everythingSent()).contains("GROUP_NOT_ACTIVE");
        assertThat(pendingCards(alice)).isZero();
    }

    @Test
    @DisplayName("일정 조율은 28일을 넘으면, 남이 연 조율이 있으면 새로 열지 않는다 — 열린 조율은 답하라고 돌려준다")
    void aTimePollFollowsThePollRulesBeforeItIsOffered() {
        UUID team = createTeam(bob, "E2E조율규칙");
        addMember(team, alice);
        teamTurn(
                bob,
                "한 달 넘게 날 잡아 줘",
                call(
                        "propose_time_poll",
                        "{\"team\":\"t1\",\"title\":\"E2E 긴 조율\",\"unit\":\"DAY\",\"range_start\":\"2026-11-10\","
                                + "\"range_end\":\"2026-12-20\"}"));
        assertThat(model.everythingSent()).contains("RANGE_TOO_LONG");
        assertThat(pendingCards(bob)).isZero();

        ResponseEntity<String> created = post(
                "/v1/teams/" + team + "/time-polls",
                bob,
                "{\"title\":\"E2E 회식\",\"categoryType\":\"PLAIN\",\"audience\":\"ALL\",\"unit\":\"TIME\","
                        + "\"dateMode\":\"DATES\",\"dates\":[\"2026-11-07\"],\"windowStart\":\"18:00\","
                        + "\"windowEnd\":\"22:00\",\"durationMinutes\":60,\"timezone\":\"Asia/Seoul\","
                        + "\"myAnswer\":{\"none\":false,\"slotStarts\":[\"2026-11-07T19:00:00+09:00\"]}}");
        assertThat(created.getStatusCode().is2xxSuccessful())
                .as(created.getBody())
                .isTrue();
        model.reset();
        teamTurn(
                alice,
                "회식 시간 맞춰 보자",
                call(
                        "propose_time_poll",
                        "{\"team\":\"t1\",\"title\":\"E2E 회식 다시\",\"window_start\":\"18:00\","
                                + "\"window_end\":\"22:00\"}"));

        assertThat(model.everythingSent()).contains("ANSWER_OPEN_POLL").contains("E2E 회식");
        assertThat(pendingCards(alice)).isZero();
    }

    @Test
    @DisplayName("메모 길이 한도·공유 중이 아닌 멈추기·이미 해낸 날의 완료는 카드를 만들지 않는다")
    void scheduleCardsThatWouldFailAreNotOffered() {
        String long1 = "가".repeat(501);
        UUID todo = createCategory(alice, "E2E할일규칙", "TODO");
        String report = createSchedule(alice, "E2E 규칙 보고서", todo);
        HttpHeaders headers = bearer(alice);
        assertThat(http.exchange(
                                "/v1/schedules/" + report + "/completions/2026-11-04",
                                HttpMethod.PUT,
                                new HttpEntity<>(headers),
                                String.class)
                        .getStatusCode()
                        .is2xxSuccessful())
                .isTrue();
        model.then(request -> calls(call("ask_schedule", "{\"task\":\"정리해 줘\"}")))
                .then(request -> calls(call("list_schedules", "{\"from\":\"2026-11-04\",\"to\":\"2026-11-04\"}")))
                .then(request -> calls(
                        call("propose_memo", "{\"text\":\"" + long1 + "\"}"),
                        call("propose_share", "{\"action\":\"STOP\",\"schedule\":\"s1\"}"),
                        call("propose_complete", "{\"schedule\":\"s1\",\"date\":\"2026-11-04\"}")))
                .then(request -> AgentModelReply.answer("못 함"))
                .then(request -> AgentModelReply.answer("할 수 없었어요."));
        runInterpretationJob.run(UUID.fromString(submit(alice, "정리해 줘")));

        assertThat(model.everythingSent())
                .contains("MEMO_LENGTH_LIMIT")
                .contains("NOT_SHARING")
                .contains("ALREADY_DONE_THAT_DAY");
        assertThat(pendingCards(alice)).isZero();
    }

    @Test
    @DisplayName("음력 생일은 음력 달 자료로 찾은 날의 매년 음력 기념일이 된다 — 모델이 스스로 양력으로 바꾼 보통 일정을 코드가 되돌린다")
    void aLunarBirthdayKeepsTheWrittenDayAsAYearlyAnniversary() throws Exception {
        model.then(request -> calls(call("ask_schedule", "{\"task\":\"음력 3월 3일 엄마 생신\"}")))
                .then(request -> calls(call(
                        "propose_creates",
                        "{\"items\":[{\"title\":\"엄마 생신\",\"start\":\"2027-04-09\",\"kind\":\"PLAIN\","
                                + "\"repeat\":\"YEARLY\",\"confidence\":70}]}")))
                .then(request -> AgentModelReply.answer("제안함"))
                .then(request -> AgentModelReply.answer("엄마 생신을 제안했어요."));
        String job = submit(alice, "음력 3월 3일 엄마 생신");
        runInterpretationJob.run(UUID.fromString(job));

        JsonNode proposed = proposalsOf(alice, job).get(0).path("proposedSchedule");
        LocalDate expected = new ScheduleLunar(LunarCalendarKind.KOREAN, 3, 3, false)
                .nextOnOrAfter(LocalDate.now(SEOUL))
                .orElseThrow();
        assertThat(proposed.path("kind").asText()).isEqualTo("ANNIVERSARY");
        assertThat(proposed.path("recurrence").asText()).isEqualTo("YEARLY");
        assertThat(proposed.path("lunar").path("month").asInt()).isEqualTo(3);
        assertThat(proposed.path("lunar").path("day").asInt()).isEqualTo(3);
        assertThat(proposed.path("description").asText("")).doesNotContain("음력");
        assertThat(OffsetDateTime.parse(proposed.path("startAt").asText())
                        .atZoneSameInstant(SEOUL)
                        .toLocalDate())
                .isEqualTo(expected);
    }

    @Test
    @DisplayName("코스 줄에 칸이 하나 더 붙어도 여정의 코스가 된다 — 거절하지 않는다")
    void aStopLineWithAnExtraBarStillBecomesAStop() throws Exception {
        model.then(request -> calls(call("ask_schedule", "{\"task\":\"강릉 여행\"}")))
                .then(request -> calls(call(
                        "propose_creates",
                        "{\"items\":[{\"title\":\"강릉 여행\",\"start\":\"2026-11-07\",\"end\":\"2026-11-08\","
                                + "\"kind\":\"ITINERARY\",\"stops\":[\"|||안목 카페|\",\"2026-11-08|||경포대|경포\"],"
                                + "\"confidence\":95}]}")))
                .then(request -> AgentModelReply.answer("제안함"))
                .then(request -> AgentModelReply.answer("강릉 여행을 제안했어요."));
        String job = submit(alice, "다음 주 토요일부터 1박 2일 강릉 여행, 안목 카페 가고 경포대도 갈래");
        runInterpretationJob.run(UUID.fromString(job));

        assertThat(model.everythingSent()).doesNotContain("INVALID_INPUT");
        JsonNode stops = proposalsOf(alice, job).get(0).path("proposedSchedule").path("courseStops");
        assertThat(stops.findValuesAsText("title")).containsExactly("안목 카페", "경포대");
    }

    @Test
    @DisplayName("같은 날 같은 이름·같은 시각의 새 일정은 제안하지 않고 있는 일정을 돌려준다 — 시각이 다르면 제안한다")
    void theSameScheduleOnTheSameDayIsNotProposedTwice() {
        createSchedule(alice, "E2E 치과", null);
        model.then(request -> calls(call("ask_schedule", "{\"task\":\"4일 10시 치과\"}")))
                .then(request -> calls(call(
                        "propose_creates",
                        "{\"items\":[{\"title\":\"e2e  치과\",\"start\":\"2026-11-04T10:00\",\"confidence\":90},"
                                + "{\"title\":\"E2E 치과\",\"start\":\"2026-11-04T15:00\",\"confidence\":90}]}")))
                .then(request -> AgentModelReply.answer("하나는 이미 있음"))
                .then(request -> AgentModelReply.answer("10시 치과는 이미 있어요."));
        runInterpretationJob.run(UUID.fromString(submit(alice, "4일 10시 치과")));

        assertThat(model.everythingSent()).contains("ALREADY_ON_THE_CALENDAR");
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM interpretations WHERE user_id = ? AND type = 'CREATE'",
                        Integer.class,
                        alice))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("같은 대상의 새 카드가 앞 카드를 닫고, 다시 눌러도 안 될 까닭으로 막힌 카드는 서버가 닫는다")
    void aNewerCardClosesTheOlderOneAndALastingFailureClosesTheCard() throws Exception {
        UUID team = createTeam(alice, "E2E갈음");
        teamTurn(alice, "이름 E2E러닝으로", call("propose_edit_team", "{\"team\":\"t1\",\"name\":\"E2E러닝\"}"));
        UUID first = jdbc.queryForObject(
                "SELECT id FROM ai_pending_actions WHERE user_id = ? AND kind = 'edit_team'", UUID.class, alice);
        model.reset();
        teamTurn(alice, "아니 E2E러닝크루로", call("propose_edit_team", "{\"team\":\"t1\",\"name\":\"E2E러닝크루\"}"));

        assertThat(jdbc.queryForMap("SELECT status, closed_reason FROM ai_pending_actions WHERE id = ?", first))
                .containsEntry("status", "DECLINED")
                .containsEntry("closed_reason", "SUPERSEDED");
        assertThat(pendingCards(alice)).isEqualTo(1);
        String conversation = get("/v1/ai-conversation", alice).getBody();
        assertThat(json.readTree(conversation).path("content").toString())
                .contains("\"closedActions\":[{\"actionId\":\"" + first + "\"")
                .contains("\"closedReason\":\"SUPERSEDED\"");

        UUID second = jdbc.queryForObject(
                "SELECT id FROM ai_pending_actions WHERE user_id = ? AND status = 'PENDING'", UUID.class, alice);
        jdbc.update("UPDATE teams SET status = 'ARCHIVED', archived_at = now() WHERE id = ?", team);
        ResponseEntity<String> refused = post("/v1/ai-actions/" + second + "/confirm", alice, "");

        assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.GONE);
        assertThat(refused.getBody()).contains("끝난 모임이에요.");
        assertThat(jdbc.queryForMap(
                        "SELECT status, closed_reason, closed_message FROM ai_pending_actions WHERE id = ?", second))
                .containsEntry("status", "DECLINED")
                .containsEntry("closed_reason", "CANNOT_SUCCEED")
                .containsEntry("closed_message", "끝난 모임이에요.");
    }

    @Test
    @DisplayName("바꾸기 카드를 고쳐 말하면 같은 도구를 다시 불러 앞 카드를 접는다 — 고치기 도구는 그 길을 알려 준다")
    void aChangeCardIsCorrectedByProposingAgain() {
        createSchedule(alice, "E2E 고칠 회의", null);
        model.then(request -> calls(call("ask_schedule", "{\"task\":\"회의 4시로\"}")))
                .then(request -> calls(call("list_schedules", "{\"from\":\"2026-11-04\",\"to\":\"2026-11-04\"}")))
                .then(request ->
                        calls(call("propose_update", "{\"schedule\":\"s1\",\"new_time\":\"16:00\",\"confidence\":50}")))
                .then(request -> AgentModelReply.answer("카드"))
                .then(request -> AgentModelReply.answer("아래 카드에서 확인해 주세요."));
        String first = submit(alice, "회의 4시로");
        runInterpretationJob.run(UUID.fromString(first));
        UUID card = jdbc.queryForObject(
                "SELECT id FROM interpretations WHERE user_id = ? AND type = 'UPDATE'", UUID.class, alice);

        model.reset();
        model.then(request -> calls(call("ask_schedule", "{\"task\":\"p1 아니 5시로\"}")))
                .then(request -> calls(
                        call("propose_revision", "{\"proposal\":\"p1\",\"new_time\":\"17:00\",\"confidence\":50}"),
                        call("list_schedules", "{\"from\":\"2026-11-04\",\"to\":\"2026-11-04\"}")))
                .then(request ->
                        calls(call("propose_update", "{\"schedule\":\"s1\",\"new_time\":\"17:00\",\"confidence\":50}")))
                .then(request -> AgentModelReply.answer("고친 카드"))
                .then(request -> AgentModelReply.answer("5시로 고친 카드를 만들었어요."));
        runInterpretationJob.run(UUID.fromString(submit(alice, "아니 5시로")));

        assertThat(model.everythingSent()).contains("PROPOSE_AGAIN_IN_FULL");
        assertThat(jdbc.queryForObject("SELECT status FROM interpretations WHERE id = ?", String.class, card))
                .isEqualTo("CORRECTED");
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM interpretations WHERE user_id = ? AND type = 'UPDATE' AND status = 'PENDING'",
                        Integer.class,
                        alice))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("기다리는 확인 카드는 말로 닫는다 — 닫은 턴에 남는다")
    void aWaitingConfirmCardIsDismissedInWords() throws Exception {
        createTeam(alice, "E2E닫기");
        teamTurn(alice, "이름 E2E닫힘으로", call("propose_edit_team", "{\"team\":\"t1\",\"name\":\"E2E닫힘\"}"));
        UUID card = jdbc.queryForObject(
                "SELECT id FROM ai_pending_actions WHERE user_id = ? AND kind = 'edit_team'", UUID.class, alice);
        model.reset();
        model.then(request -> calls(call("ask_team", "{\"task\":\"a1 그거 하지 마\"}")))
                .then(request -> calls(call("dismiss_card", "{\"card\":\"a1\"}")))
                .then(request -> AgentModelReply.answer("닫음"))
                .then(request -> AgentModelReply.answer("카드를 닫았어요."));
        String job = submit(alice, "그거 하지 마");
        runInterpretationJob.run(UUID.fromString(job));

        assertThat(jdbc.queryForMap(
                        "SELECT status, closed_reason, closed_by_request_id FROM ai_pending_actions WHERE id = ?",
                        card))
                .containsEntry("status", "DECLINED")
                .containsEntry("closed_reason", "DISMISSED")
                .containsEntry("closed_by_request_id", UUID.fromString(job));
    }

    @Test
    @DisplayName("카드의 [수정하기] 화면에서 저장하면 DONE_IN_APP으로 닫힌다 — 주인만, 기다릴 때만, Omni는 한 것으로 읽는다")
    void aCardSavedInTheAppScreenClosesAsDoneInApp() throws Exception {
        createTeam(alice, "E2E앱저장");
        teamTurn(alice, "이름 E2E앱에서로", call("propose_edit_team", "{\"team\":\"t1\",\"name\":\"E2E앱에서\"}"));
        UUID card = jdbc.queryForObject(
                "SELECT id FROM ai_pending_actions WHERE user_id = ? AND kind = 'edit_team'", UUID.class, alice);

        assertThat(post("/v1/ai-actions/" + card + "/done-in-app", bob, "").getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(pendingCards(alice)).isEqualTo(1);

        ResponseEntity<String> closed = post("/v1/ai-actions/" + card + "/done-in-app", alice, "");

        assertThat(closed.getStatusCode()).as(closed.getBody()).isEqualTo(HttpStatus.OK);
        var body = json.readTree(closed.getBody());
        assertThat(body.path("status").asText()).isEqualTo("DECLINED");
        assertThat(body.path("closedReason").asText()).isEqualTo("DONE_IN_APP");
        assertThat(get("/v1/teams/" + teams.getFirst(), alice).getBody()).contains("E2E앱저장");
        assertThat(json.readTree(get("/v1/ai-conversation", alice).getBody())
                        .path("content")
                        .toString())
                .contains("\"closedReason\":\"DONE_IN_APP\"");
        assertThat(post("/v1/ai-actions/" + card + "/done-in-app", alice, "").getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);
        assertThat(post("/v1/ai-actions/" + card + "/confirm", alice, "").getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);

        model.reset();
        model.then(request -> calls(call("ask_team", "{\"task\":\"a1 그거 하지 마\"}")))
                .then(request -> calls(call("dismiss_card", "{\"card\":\"a1\"}")))
                .then(request -> AgentModelReply.answer("이미 함"))
                .then(request -> AgentModelReply.answer("이미 화면에서 저장하셨어요."));
        runInterpretationJob.run(UUID.fromString(submit(alice, "그거 하지 마")));

        assertThat(model.everythingSent()).contains("ALREADY_DONE_BY_THE_USER_IN_THE_APP");
        assertThat(jdbc.queryForObject("SELECT closed_reason FROM ai_pending_actions WHERE id = ?", String.class, card))
                .isEqualTo("DONE_IN_APP");
    }

    @Test
    @DisplayName("거절한 카드는 DONE_IN_APP으로 닫을 수 없다")
    void aDeclinedCardCannotBeClosedAsDoneInApp() {
        createTeam(alice, "E2E거절후");
        teamTurn(alice, "이름 E2E거절로", call("propose_edit_team", "{\"team\":\"t1\",\"name\":\"E2E거절\"}"));
        UUID card = jdbc.queryForObject(
                "SELECT id FROM ai_pending_actions WHERE user_id = ? AND kind = 'edit_team'", UUID.class, alice);
        assertThat(post("/v1/ai-actions/" + card + "/decline", alice, "").getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(post("/v1/ai-actions/" + card + "/done-in-app", alice, "").getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);
        assertThat(jdbc.queryForMap("SELECT status, closed_reason FROM ai_pending_actions WHERE id = ?", card))
                .containsEntry("status", "DECLINED")
                .containsEntry("closed_reason", null);
    }

    @Test
    @DisplayName("일정 목록을 물으면 대화 턴에 목록 카드(앞 5줄 + 전부의 수)가 남고 나머지는 AI 없이 페이지로 읽는다")
    void aListQuestionLeavesAListCardThatPagesWithoutAi() throws Exception {
        for (int i = 0; i < 7; i++) {
            createSchedule(alice, "E2E 목록 " + i, null);
        }
        model.then(request -> calls(call("show_schedules", "{\"from\":\"2026-11-04\",\"to\":\"2026-11-04\"}")))
                .then(request -> AgentModelReply.answer("4일에 일정이 7개 있어요."));
        String job = submit(alice, "4일 일정 뭐 있어?");
        runInterpretationJob.run(UUID.fromString(job));

        var turn = json.readTree(get("/v1/ai-conversation", alice).getBody())
                .path("content")
                .get(0);
        assertThat(turn.path("answer").asText()).isEqualTo("4일에 일정이 7개 있어요.");
        assertThat(turn.path("view").path("total").asInt()).isEqualTo(7);
        assertThat(turn.path("view").path("items")).hasSize(5);
        var page = json.readTree(
                get("/v1/ai-conversation/" + job + "/view/items", alice).getBody());
        assertThat(page.path("content")).hasSize(7);
        assertThat(model.requests()).hasSize(2);
    }

    @Test
    @DisplayName("한 응답은 제안·카드를 열다섯까지 — 맡긴 에이전트를 두 번 불러도 함께 세고, 넘는 것은 만들지 않고 더 있다고 알린다")
    void oneAnswerMakesAtMostFifteenProposals() {
        // 안내가 두 번 맡긴다 — 앞 응답이 만든 12장을 뒤 호출의 상한에서 뺀다(ToolInput#proposalsLeft).
        model.then(request -> calls(call("ask_schedule", "{\"task\":\"열여섯 개 넣어 줘\"}")))
                .then(request -> calls(creates(1, 12)))
                .then(request -> AgentModelReply.answer("열두 개를 만들었어요"))
                .then(request -> calls(call("ask_schedule", "{\"task\":\"나머지 네 개 넣어 줘\"}")))
                .then(request -> calls(creates(13, 16)))
                .then(request -> AgentModelReply.answer("세 개만"))
                .then(request -> AgentModelReply.answer("열다섯 개를 만들었어요. 더 있어요."));
        runInterpretationJob.run(UUID.fromString(submit(alice, "열여섯 개 넣어 줘")));

        assertThat(model.everythingSent())
                .contains("\"proposed\":3,\"more\":true,\"left_out\":1,\"made_until\":\"2026-12-15T10:00\"");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM interpretations WHERE user_id = ?", Integer.class, alice))
                .isEqualTo(15);
    }

    // ── 도우미 ──────────────────────────────────────────────────────────────────────────────

    /** 일정 에이전트의 새 일정 카드 from~to번을 한 호출로 — 12월 그날 10시. */
    private ToolCall creates(int from, int to) {
        StringBuilder items = new StringBuilder();
        for (int i = from; i <= to; i++) {
            items.append(i == from ? "" : ",")
                    .append("{\"title\":\"E2E 상한 %d\",\"start\":\"2026-12-%02dT10:00\",\"confidence\":90}"
                            .formatted(i, i));
        }
        return call("propose_creates", "{\"items\":[" + items + "]}");
    }

    /** 안내 → 모임 에이전트(모임 목록 → 주어진 호출) → 말 답. */
    private void teamTurn(UUID user, String said, ToolCall... proposing) {
        model.then(request -> calls(call("ask_team", "{\"task\":\"" + said + "\"}")))
                .then(request -> calls(call("list_teams", "{}")))
                .then(request -> calls(proposing))
                .then(request -> AgentModelReply.answer("결과"))
                .then(request -> AgentModelReply.answer("결과를 알려 드려요."));
        runInterpretationJob.run(UUID.fromString(submit(user, said)));
    }

    private int pendingCards(UUID user) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM ai_pending_actions WHERE user_id = ? AND status = 'PENDING'",
                Integer.class,
                user);
    }

    private void addMember(UUID team, UUID user) {
        jdbc.update(
                "INSERT INTO team_members (team_id, user_id, role, joined_at, joined_generation) VALUES (?, ?, 'MEMBER', now(), 1)",
                team,
                user);
    }

    private UUID createTeam(UUID owner, String name) {
        ResponseEntity<String> created = post("/v1/teams", owner, "{\"name\":\"" + name + "\",\"color\":\"#FF8A00\"}");
        assertThat(created.getStatusCode().is2xxSuccessful())
                .as(created.getBody())
                .isTrue();
        UUID team = UUID.fromString(idIn(created.getBody()));
        teams.add(team);
        return team;
    }

    private UUID createCategory(UUID owner, String name, String type) {
        ResponseEntity<String> created = post(
                "/v1/categories", owner, "{\"name\":\"" + name + "\",\"color\":\"#FF8A00\",\"type\":\"" + type + "\"}");
        assertThat(created.getStatusCode().is2xxSuccessful())
                .as(created.getBody())
                .isTrue();
        return UUID.fromString(idIn(created.getBody()));
    }

    private String createSchedule(UUID owner, String title, UUID category) {
        ResponseEntity<String> created = post(
                "/v1/schedules",
                owner,
                "{\"title\":\"" + title + "\",\"startAt\":\"2026-11-04T10:00:00+09:00\","
                        + "\"endAt\":\"2026-11-04T11:00:00+09:00\",\"allDay\":false,\"timezone\":\"Asia/Seoul\""
                        + (category == null ? "" : ",\"categoryId\":\"" + category + "\"") + "}");
        assertThat(created.getStatusCode().is2xxSuccessful())
                .as(created.getBody())
                .isTrue();
        return idIn(created.getBody());
    }

    private String idIn(String body) {
        Matcher matcher = ID.matcher(body);
        assertThat(matcher.find()).as(body).isTrue();
        return matcher.group(1);
    }

    private AgentModelReply calls(ToolCall... calls) {
        return AgentModelReply.calls(calls);
    }

    private ToolCall call(String name, String arguments) {
        try {
            return new ToolCall(UUID.randomUUID().toString(), name, json.readTree(arguments));
        } catch (com.fasterxml.jackson.core.JsonProcessingException wrong) {
            throw new IllegalArgumentException(wrong);
        }
    }

    private UUID newUser() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO users (id, timezone, nickname) VALUES (?, ?, ?)",
                id,
                "Asia/Seoul",
                "e2e-" + id.toString().substring(0, 8));
        return id;
    }

    private String submit(UUID user, String text) {
        ResponseEntity<String> sent = post("/v1/schedule-interpretations", user, "{\"text\":\"" + text + "\"}");
        assertThat(sent.getStatusCode()).as(sent.getBody()).isEqualTo(HttpStatus.ACCEPTED);
        Matcher matcher = JOB_ID.matcher(sent.getBody());
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    private JsonNode proposalsOf(UUID user, String job) throws Exception {
        ResponseEntity<String> found = get("/v1/interpretation-jobs/" + job + "/proposals", user);
        assertThat(found.getStatusCode().is2xxSuccessful()).as(found.getBody()).isTrue();
        return json.readTree(found.getBody());
    }

    private ResponseEntity<String> get(String path, UUID user) {
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(bearer(user)), String.class);
    }

    private ResponseEntity<String> post(String path, UUID user, String body) {
        HttpHeaders headers = bearer(user);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return http.exchange(path, HttpMethod.POST, new HttpEntity<>(body, headers), String.class);
    }

    private HttpHeaders bearer(UUID user) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(tokenIssuer.issueAccessToken(user).value());
        return headers;
    }
}
