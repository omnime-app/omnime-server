package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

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
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;
import com.jaeychoi.omnime.domain.interpretation.proposal.StepEdits;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseEdit;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseEdits;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseStopSet;
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;

/**
 * 보장: 하위 작업·코스·변경 제안의 "수정하기"는 서버가 화면의 값을 앱의 저장과 같은 규칙으로 적고 제안을 닫는 한 요청이다. 닫힌 제안은 그냥
 * 받아들인 것과 {@code acceptedEdited}로 갈리고 다시 불러와도 그대로다. 남의 제안·처리한 제안·종류가 다른 길은 막히고, 적지 못하면 제안은
 * 대기로 남는다(2026-10-31). 제안은 저장소로 바로 심는다 — 모델을 부르지 않는다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(AgentE2EConfig.class)
class ProposalEditedAcceptE2ETest {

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
    private ScheduleProposalRepository proposals;

    private final ObjectMapper json = new ObjectMapper();
    private final List<UUID> users = new ArrayList<>();
    private UUID alice;
    private UUID bob;

    @BeforeEach
    void setUp() {
        alice = newUser();
        bob = newUser();
    }

    @AfterEach
    void tearDown() {
        users.forEach(user -> jdbc.update("DELETE FROM users WHERE id = ?", user));
    }

    @Test
    @DisplayName("하위 작업 제안을 화면의 목록으로 고쳐 받으면 그 목록이 적히고, 다시 불러와도 '고쳐서 받아들임'이다. 남의 것·두 번째는 막힌다")
    void editedStepsAreWrittenAndTheProposalStaysMarked() throws Exception {
        String report = todoWithSteps(alice, "E2E 보고서", "초안", "검토");
        UUID add = seed(alice, ProposalType.ADD_STEPS, report);
        UUID edit = seed(alice, ProposalType.EDIT_STEPS, report);
        String addPath = "/v1/schedule-proposals/" + add + "/accept-edited-steps";
        String body = "{\"titles\":[\"초안\",\"팀원 미팅\",\"검토\"]}";

        assertThat(post(addPath, bob, body).getStatusCode()).as("남의 제안").isEqualTo(HttpStatus.NOT_FOUND);
        ResponseEntity<String> accepted = post(addPath, alice, body);

        assertThat(accepted.getStatusCode()).as(accepted.getBody()).isEqualTo(HttpStatus.OK);
        JsonNode schedule = json.readTree(accepted.getBody()).path("schedules").get(0);
        assertThat(schedule.path("id").asText()).isEqualTo(report);
        assertThat(stepsOf(alice, report)).containsExactly("초안", "팀원 미팅", "검토");
        assertThat(proposalIn(alice, "ACCEPTED", add).path("acceptedEdited").asBoolean())
                .isTrue();
        assertThat(proposalIn(alice, "PENDING", add)).as("대기 목록에서 빠진다").isNull();

        ResponseEntity<String> again = post(addPath, alice, "{\"titles\":[\"다시\"]}");
        assertThat(again.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(code(again)).isEqualTo("PROPOSAL_ALREADY_RESOLVED");
        assertThat(stepsOf(alice, report)).containsExactly("초안", "팀원 미팅", "검토");

        ResponseEntity<String> edited =
                post("/v1/schedule-proposals/" + edit + "/accept-edited-steps", alice, "{\"titles\":[\"초안 쓰기\"]}");
        assertThat(edited.getStatusCode()).as(edited.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(stepsOf(alice, report)).containsExactly("초안 쓰기");
        assertThat(proposalIn(alice, "ACCEPTED", edit).path("acceptedEdited").asBoolean())
                .isTrue();
    }

    @Test
    @DisplayName("코스 고치기 제안을 화면의 더하기·바꾸기·빼기로 고쳐 받는다. 기간 밖이 섞이면 아무것도 쓰지 않고 제안은 대기로 남는다")
    void editedCourseIsWrittenAtOnceOrNotAtAll() throws Exception {
        LocalDate first = LocalDate.now(SEOUL).plusDays(14);
        String trip = itinerary(alice, "E2E 강릉 여행", first);
        String cafe = addStop(alice, trip, first, "안목 카페");
        String tofu = addStop(alice, trip, first.plusDays(1), "초당 순두부");
        UUID proposal = seed(alice, ProposalType.EDIT_COURSE, trip);
        String path = "/v1/schedule-proposals/" + proposal + "/accept-edited-course";

        ResponseEntity<String> outside = post(
                path,
                alice,
                "{\"added\":[{\"day\":\"" + first.plusDays(30) + "\",\"title\":\"속초\"}],\"removed\":[\"" + tofu
                        + "\"]}");

        assertThat(outside.getStatusCode()).as(outside.getBody()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(code(outside)).isEqualTo("COURSE_STOP_OUT_OF_RANGE");
        assertThat(courseOf(alice, trip)).containsExactly("안목 카페", "초당 순두부");
        JsonNode waiting = proposalIn(alice, "PENDING", proposal);
        assertThat(waiting).as("제안은 대기로 남는다").isNotNull();
        assertThat(waiting.path("acceptedEdited").asBoolean()).isFalse();

        ResponseEntity<String> accepted = post(
                path,
                alice,
                "{\"added\":[{\"day\":\"" + first.plusDays(1) + "\",\"time\":\"15:00\",\"title\":\"경포대\"}],"
                        + "\"changed\":[{\"stopId\":\"" + cafe + "\",\"stop\":{\"day\":\"" + first
                        + "\",\"time\":\"11:00\",\"title\":\"안목 카페\",\"memo\":\"창가\"}}],"
                        + "\"removed\":[\"" + tofu + "\"]}");

        assertThat(accepted.getStatusCode()).as(accepted.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(courseOf(alice, trip)).containsExactly("안목 카페", "경포대");
        JsonNode stops = detail(alice, trip).path("courseStops");
        assertThat(stops.get(0).path("memo").asText()).isEqualTo("창가");
        assertThat(stops.get(0).path("time").asText()).isEqualTo("11:00");
        assertThat(proposalIn(alice, "ACCEPTED", proposal)
                        .path("acceptedEdited")
                        .asBoolean())
                .isTrue();
    }

    @Test
    @DisplayName("변경 제안의 고쳐서 받기도 표시가 남고, 그냥 받아들인 제안에는 없다. 종류가 다른 길은 409 NOT_EDITABLE")
    void editedChangeIsMarkedPlainAcceptIsNotAndWrongKindsAreRefused() throws Exception {
        String report = todoWithSteps(alice, "E2E 회의", "안건");
        UUID change = seed(alice, ProposalType.UPDATE, report);
        UUID plain = seed(alice, ProposalType.ADD_STEPS, report);
        UUID steps = seed(alice, ProposalType.EDIT_STEPS, report);

        ResponseEntity<String> wrong =
                post("/v1/schedule-proposals/" + steps + "/accept-edited-course", alice, "{\"removed\":[]}");
        assertThat(wrong.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(code(wrong)).isEqualTo("NOT_EDITABLE");
        ResponseEntity<String> wrongChange =
                post("/v1/schedule-proposals/" + change + "/accept-edited-steps", alice, "{\"titles\":[\"안건\"]}");
        assertThat(code(wrongChange)).isEqualTo("NOT_EDITABLE");

        ResponseEntity<String> edited =
                post("/v1/schedule-proposals/" + change + "/accept-edited-change", alice, "{\"title\":\"E2E 주간 회의\"}");
        ResponseEntity<String> accepted = post("/v1/schedule-proposals/" + plain + "/accept", alice, "{}");

        assertThat(edited.getStatusCode()).as(edited.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(accepted.getStatusCode()).as(accepted.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(detail(alice, report).path("title").asText()).isEqualTo("E2E 주간 회의");
        assertThat(proposalIn(alice, "ACCEPTED", change).path("acceptedEdited").asBoolean())
                .isTrue();
        JsonNode plainCard = proposalIn(alice, "ACCEPTED", plain);
        assertThat(plainCard.path("status").asText()).isEqualTo("ACCEPTED");
        assertThat(plainCard.path("acceptedEdited").asBoolean()).isFalse();
        assertThat(proposalIn(alice, "PENDING", steps).path("acceptedEdited").asBoolean())
                .isFalse();
    }

    // ── 도우미 ──────────────────────────────────────────────────────────────────────────────

    /** 대상이 하나로 정해진 대기 제안을 심는다. 해석 결과가 저장되는 것과 같은 길(저장소)이다. */
    private UUID seed(UUID user, ProposalType type, String target) {
        ScheduleDraft draft = type == ProposalType.UPDATE
                ? new ScheduleDraft(
                        null, null, null, null, null, null, null, "판교", null, null, null, null, null, null, null)
                : new ScheduleDraft(
                        "대상", null, null, null, null, null, null, null, null, null, null, null, null, null, null);
        ScheduleProposal proposal = ScheduleProposal.pending(
                user,
                null,
                type,
                List.of(UUID.fromString(target)),
                List.of(),
                null,
                0.9,
                false,
                "E2E 제안",
                List.of(),
                draft,
                InterpretationTrace.unknown(),
                type.touchesSteps() ? List.of("팀원 미팅") : List.of(),
                StepEdits.none(),
                null,
                0,
                type.touchesCourse()
                        ? CourseEdits.said(List.of(CourseEdit.add(new CourseStopSet(null, 1, null, "경포대", null))))
                        : CourseEdits.none());
        return proposals.save(proposal).id();
    }

    /** 그 상태 목록에서 이 제안. 없으면 null. */
    private JsonNode proposalIn(UUID user, String status, UUID id) throws Exception {
        ResponseEntity<String> listed = get("/v1/schedule-proposals?status=" + status, user);
        assertThat(listed.getStatusCode()).as(listed.getBody()).isEqualTo(HttpStatus.OK);
        for (JsonNode card : json.readTree(listed.getBody())) {
            if (id.toString().equals(card.path("id").asText())) {
                return card;
            }
        }
        return null;
    }

    private String todoWithSteps(UUID owner, String title, String... steps) throws Exception {
        String todo = createCategory(owner, "할 일", "TODO");
        LocalDate day = LocalDate.now(SEOUL).plusDays(7);
        String id = created(post(
                "/v1/schedules",
                owner,
                "{\"title\":\"" + title + "\",\"startAt\":\"" + day + "T10:00:00+09:00\",\"endAt\":\"" + day
                        + "T11:00:00+09:00\",\"allDay\":false,\"timezone\":\"Asia/Seoul\",\"categoryId\":\"" + todo
                        + "\"}"));
        HttpHeaders headers = bearer(owner);
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<String> put = http.exchange(
                "/v1/schedules/" + id + "/steps",
                HttpMethod.PUT,
                new HttpEntity<>("{\"titles\":[\"" + String.join("\",\"", steps) + "\"]}", headers),
                String.class);
        assertThat(put.getStatusCode().is2xxSuccessful()).as(put.getBody()).isTrue();
        return id;
    }

    /** 사흘짜리 여정. */
    private String itinerary(UUID owner, String title, LocalDate first) throws Exception {
        String category = createCategory(owner, "여정", "ITINERARY");
        return created(post(
                "/v1/schedules",
                owner,
                "{\"title\":\"" + title + "\",\"startAt\":\"" + first + "T00:00:00+09:00\",\"endAt\":\""
                        + first.plusDays(3) + "T00:00:00+09:00\",\"allDay\":true,\"timezone\":\"Asia/Seoul\","
                        + "\"categoryId\":\"" + category + "\"}"));
    }

    private String addStop(UUID owner, String trip, LocalDate day, String title) throws Exception {
        ResponseEntity<String> added = post(
                "/v1/schedules/" + trip + "/course-stops",
                owner,
                "{\"stops\":[{\"day\":\"" + day + "\",\"title\":\"" + title + "\"}]}");
        assertThat(added.getStatusCode()).as(added.getBody()).isEqualTo(HttpStatus.CREATED);
        for (JsonNode stop : json.readTree(added.getBody())) {
            if (title.equals(stop.path("title").asText())) {
                return stop.path("id").asText();
            }
        }
        throw new IllegalStateException("no stop " + title);
    }

    private String createCategory(UUID owner, String name, String type) throws Exception {
        return created(post(
                "/v1/categories",
                owner,
                "{\"name\":\"" + name + "\",\"color\":\"#FF8A00\",\"type\":\"" + type + "\"}"));
    }

    private String created(ResponseEntity<String> response) throws Exception {
        assertThat(response.getStatusCode().is2xxSuccessful())
                .as(response.getBody())
                .isTrue();
        return json.readTree(response.getBody()).path("id").asText();
    }

    private List<String> stepsOf(UUID user, String schedule) throws Exception {
        List<String> titles = new ArrayList<>();
        detail(user, schedule)
                .path("steps")
                .forEach(step -> titles.add(step.path("title").asText()));
        return titles;
    }

    private List<String> courseOf(UUID user, String schedule) throws Exception {
        List<String> titles = new ArrayList<>();
        detail(user, schedule)
                .path("courseStops")
                .forEach(stop -> titles.add(stop.path("title").asText()));
        return titles;
    }

    private JsonNode detail(UUID user, String schedule) throws Exception {
        ResponseEntity<String> found = get("/v1/schedules/" + schedule, user);
        assertThat(found.getStatusCode()).as(found.getBody()).isEqualTo(HttpStatus.OK);
        return json.readTree(found.getBody());
    }

    private String code(ResponseEntity<String> response) throws Exception {
        return json.readTree(response.getBody()).path("code").asText();
    }

    private UUID newUser() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO users (id, timezone, nickname) VALUES (?, ?, ?)",
                id,
                "Asia/Seoul",
                "e2e-" + id.toString().substring(0, 8));
        users.add(id);
        return id;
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
