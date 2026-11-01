package com.jaeychoi.omnime.app.api.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationIdentity;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationTokens;
import com.jaeychoi.omnime.domain.integration.message.AcceptedDelivery;
import com.jaeychoi.omnime.domain.integration.message.ScreeningCandidate;
import com.jaeychoi.omnime.domain.integration.message.StoreScreenedMessage;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoom;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomRepository;
import com.jaeychoi.omnime.domain.interpretation.job.EnqueueInterpretation;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;
import com.jaeychoi.omnime.domain.interpretation.job.RoomOrigin;
import com.jaeychoi.omnime.domain.interpretation.job.RoomPost;
import com.jaeychoi.omnime.domain.interpretation.job.RunInterpretationJob;
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;
import com.jaeychoi.omnime.infrastructure.persistence.TeamCleanup;

/**
 * 메신저 연동을 모임에 붙인 흐름을 실제 HTTP · Postgres · Redis로 두드린다(2026-10-05 연동 모임 서버 설계 13절 E2E).
 *
 * <ul>
 *   <li>모임 연동의 방 메시지 → 받는 연동 저장 → 해석 잡(모임) → <b>모임 제안 한 줄</b> → 멤버 모두에게 "모임" 알림
 *   <li>멤버 둘이 동시에 "모임 일정으로" → 모임 일정 하나·한 명은 409
 *   <li>모임장의 개인 자동화가 "모두 자동"이고 확신이 높아도 모임 일정을 저절로 만들지 않는다 — 대기 제안과 알림뿐이다
 *   <li>모임장 넘기기 → 해제 요청 → 커밋 뒤 제공자 해제·줄 지움
 * </ul>
 *
 * <p>AI는 대역이다(새 일정 하나). 워커는 꺼져 있어 잡은 시험이 직접 돌린다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"test", "e2eteamint"})
@Import(TeamIntegrationE2EConfig.class)
class TeamIntegrationE2ETest {

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        E2EContainers.describeTo(registry);
    }

    private static final String ROOM = "C-general";

    @Autowired
    private TestRestTemplate http;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TokenIssuer tokenIssuer;

    @Autowired
    private RecordingPushGateway push;

    @Autowired
    private RecordingOAuthGateway oauth;

    @Autowired
    private IntegrationConnectionRepository connections;

    @Autowired
    private IntegrationRoomRepository rooms;

    @Autowired
    private StoreScreenedMessage storeScreenedMessage;

    @Autowired
    private EnqueueInterpretation enqueueInterpretation;

    @Autowired
    private RunInterpretationJob runInterpretationJob;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private final ObjectMapper json = new ObjectMapper();
    private final List<UUID> users = new ArrayList<>();
    private final List<String> teams = new ArrayList<>();

    private UUID owner;
    private UUID member;
    private String team;

    @BeforeEach
    void team() throws Exception {
        push.clear();
        oauth.clear();
        owner = user();
        member = user();
        JsonNode created = json.readTree(post(
                        owner,
                        "/v1/teams",
                        "{\"name\": \"Omnime 프로젝트팀\", \"color\": \"#FF8A00\", \"joinPolicy\": \"AUTO\"}")
                .getBody());
        team = created.at("/team/id").asText();
        teams.add(team);
        String url = created.at("/invite/url").asText();
        String token = url.substring(url.lastIndexOf('/') + 1);
        assertThat(post(member, "/v1/team-invites/join", "{\"token\": \"" + token + "\"}")
                        .getStatusCode())
                .isEqualTo(HttpStatus.OK);
    }

    @AfterEach
    void cleanUp() {
        teams.forEach(id -> TeamCleanup.delete(jdbc, "id = ?::uuid", id));
        jdbc.update("DELETE FROM integration_connections WHERE user_id = ANY (?)", (Object) users.toArray(UUID[]::new));
        users.forEach(id -> jdbc.update("DELETE FROM users WHERE id = ?", id));
    }

    @Test
    void aTeamConnectionMessageBecomesOneSharedProposalThatOnlyOneMemberCanHandle() throws Exception {
        IntegrationConnection connection = connect("T1:U1");

        UUID proposalId = interpretMessage(connection, "m-1", "목요일 3시에 회의실에서 회의해요");

        assertThat(jdbc.queryForMap(
                        "SELECT user_id, team_id, status, source_provider_key, source_room_name FROM interpretations"
                                + " WHERE id = ?",
                        proposalId))
                .containsEntry("user_id", owner)
                .containsEntry("team_id", UUID.fromString(team))
                .containsEntry("status", "PENDING")
                .containsEntry("source_provider_key", "slack")
                .containsEntry("source_room_name", "general");

        JsonNode teamProposals =
                json.readTree(get(member, "/v1/teams/" + team + "/proposals").getBody());
        assertThat(teamProposals).hasSize(1);
        assertThat(teamProposals.at("/0/team/name").asText()).isEqualTo("Omnime 프로젝트팀");
        assertThat(teamProposals.at("/0/source/roomName").asText()).isEqualTo("general");
        assertThat(json.readTree(get(member, "/v1/schedule-proposals").getBody()))
                .as("멤버의 AI 탭에도 모임 꼬리표와 함께 온다")
                .anySatisfy(row -> assertThat(row.at("/team/id").asText()).isEqualTo(team));
        assertThat(json.readTree(get(owner, "/v1/schedule-proposals").getBody()))
                .as("연동한 모임장에게도 한 번만 — 개인 조회가 모임 제안을 다시 싣지 않는다")
                .hasSize(1);
        assertThat(post(owner, "/v1/schedule-proposals/" + proposalId + "/reject", "{}")
                        .getStatusCode())
                .as("개인 경로로는 모임 제안에 닿지 않는다")
                .isEqualTo(HttpStatus.NOT_FOUND);

        awaitUntil(
                Duration.ofSeconds(5),
                () -> !push.deliveriesTo(member).isEmpty()
                        && !push.deliveriesTo(owner).isEmpty());
        assertThat(push.deliveriesTo(member).getFirst().notification().title()).isEqualTo("Omnime 프로젝트팀");
        assertThat(push.deliveriesTo(member).getFirst().notification().body())
                .isEqualTo("Slack의 ‘general’에서 ‘프로젝트 회의’ 일정을 찾았어요.");

        List<HttpStatus> outcomes = acceptAtOnce(proposalId, owner, member);

        assertThat(outcomes).containsExactlyInAnyOrder(HttpStatus.CREATED, HttpStatus.CONFLICT);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM schedules s JOIN team_schedules t ON t.schedule_id = s.id"
                                + " JOIN schedule_origins o ON o.schedule_id = s.id"
                                + " WHERE o.interpretation_id = ? AND t.team_id = ?::uuid",
                        Integer.class,
                        proposalId,
                        team))
                .isEqualTo(1);
        assertThat(get(member, "/v1/teams/" + team + "/proposals").getBody()).isEqualTo("[]");
        ResponseEntity<String> late = post(member, "/v1/teams/" + team + "/proposals/" + proposalId + "/dismiss", "{}");
        assertThat(late.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(json.readTree(late.getBody()).get("code").asText()).isEqualTo("PROPOSAL_ALREADY_HANDLED");
    }

    /**
     * AI 대화에서 @으로 모임을 골라 새 일정을 말하면 그 모임 일정이 될 제안이 생긴다 — 요청한 멤버의 대화·목록에 모임 꼬리표를 달고
     * 나오고, 다른 멤버의 "AI가 찾은 일정"에는 없다. 받아들이는 길은 모임 제안과 같고 요청한 사람만 처리한다. 개인 수락 경로로는 개인
     * 일정이 되지 않는다.
     */
    @Test
    void aTeamPickedInTheChatBecomesTheRequestersOwnTeamProposal() throws Exception {
        String text = "@Omnime 프로젝트팀 목요일 3시에 회의";
        ResponseEntity<String> sent = post(
                member,
                "/v1/schedule-interpretations",
                "{\"text\":\"" + text + "\",\"mentions\":[{\"kind\":\"TEAM\",\"id\":\"" + team
                        + "\",\"start\":0,\"length\":13}]}");
        assertThat(sent.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        UUID jobId = UUID.fromString(json.readTree(sent.getBody()).get("jobId").asText());

        runInterpretationJob.run(jobId);

        UUID proposalId = jdbc.queryForObject(
                "SELECT interpretation_id FROM interpretation_jobs WHERE id = ?", UUID.class, jobId);
        assertThat(jdbc.queryForMap(
                        "SELECT user_id, team_id, asked_team_id, status FROM interpretations WHERE id = ?", proposalId))
                .containsEntry("user_id", member)
                .containsEntry("team_id", null)
                .containsEntry("asked_team_id", UUID.fromString(team))
                .containsEntry("status", "PENDING");
        assertThat(json.readTree(get(member, "/v1/schedule-proposals").getBody()))
                .as("요청한 멤버의 목록에 모임 꼬리표와 함께")
                .singleElement()
                .satisfies(row -> {
                    assertThat(row.at("/team/id").asText()).isEqualTo(team);
                    assertThat(row.at("/team/name").asText()).isEqualTo("Omnime 프로젝트팀");
                    assertThat(row.get("source").isNull()).isTrue();
                });
        assertThat(get(owner, "/v1/teams/" + team + "/proposals").getBody())
                .as("다른 멤버의 \"AI가 찾은 일정\"에는 없다")
                .isEqualTo("[]");
        assertThat(post(member, "/v1/schedule-proposals/" + proposalId + "/accept", "{}")
                        .getStatusCode())
                .as("개인 경로로는 개인 일정이 되지 않는다")
                .isEqualTo(HttpStatus.NOT_FOUND);

        List<HttpStatus> byOwner = acceptAtOnce(proposalId, owner);
        assertThat(byOwner).as("요청한 사람만 처리한다").containsExactly(HttpStatus.NOT_FOUND);
        List<HttpStatus> byMember = acceptAtOnce(proposalId, member);

        assertThat(byMember).containsExactly(HttpStatus.CREATED);
        assertThat(jdbc.queryForMap(
                        "SELECT s.user_id FROM schedules s JOIN team_schedules t ON t.schedule_id = s.id"
                                + " JOIN schedule_origins o ON o.schedule_id = s.id"
                                + " WHERE o.interpretation_id = ? AND t.team_id = ?::uuid",
                        proposalId,
                        team))
                .containsEntry("user_id", member);
        assertThat(jdbc.queryForObject("SELECT status FROM interpretations WHERE id = ?", String.class, proposalId))
                .isEqualTo("ACCEPTED");
    }

    /**
     * 모임 연동은 모임 일정을 저절로 만들지 않는다(2026-10-05 사용자 결정). 연동한 모임장의 개인 자동화가 "모두 자동"이고 AI 확신이
     * 0.95여도 찾은 일정은 대기 제안으로 올라오고 멤버에게 알림이 간다. 반영 방식을 바꾸던 길은 없다.
     */
    @Test
    void aConfidentFindingStaysPendingEvenWhenTheConnectorAutomatesEverything() throws Exception {
        IntegrationConnection connection = connect("T1:U1");
        assertThat(patch(
                                owner,
                                "/v1/me/automation-settings",
                                "{\"defaultMode\":\"AUTOMATIC\",\"sourceOverrides\":{\"SLACK\":\"AUTOMATIC\"}}")
                        .getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(patch(
                                owner,
                                "/v1/teams/" + team + "/integrations/" + connection.id(),
                                "{\"automationMode\":\"AUTOMATIC\"}")
                        .getStatusCode())
                .as("반영 방식을 바꾸는 길은 없다")
                .isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);

        UUID proposalId = interpretMessage(connection, "m-2", "목요일 3시에 회의해요");

        assertThat(jdbc.queryForMap("SELECT status, review_reason FROM interpretations WHERE id = ?", proposalId))
                .containsEntry("status", "PENDING")
                .containsEntry("review_reason", "AUTOMATION_MODE");
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM schedule_origins WHERE interpretation_id = ?", Integer.class, proposalId))
                .as("모임 일정도 개인 일정도 만들지 않는다")
                .isZero();
        JsonNode teamProposals =
                json.readTree(get(member, "/v1/teams/" + team + "/proposals").getBody());
        assertThat(teamProposals).hasSize(1);
        assertThat(teamProposals.at("/0/id").asText()).isEqualTo(proposalId.toString());
        assertThat(json.readTree(get(member, "/v1/teams/" + team + "/integrations")
                                .getBody())
                        .at("/connections/0")
                        .has("automationMode"))
                .isFalse();
        awaitUntil(
                Duration.ofSeconds(5),
                () -> !push.deliveriesTo(member).isEmpty()
                        && !push.deliveriesTo(owner).isEmpty());
        assertThat(push.deliveriesTo(member).getFirst().notification().body())
                .isEqualTo("Slack의 ‘general’에서 ‘프로젝트 회의’ 일정을 찾았어요.");
    }

    @Test
    void transferringOwnershipDisconnectsTheTeamsConnections() throws Exception {
        IntegrationConnection connection = connect("T1:U1");
        JsonNode overview = json.readTree(get(owner, "/v1/integrations").getBody());
        assertThat(overview.at("/usage/used").asInt()).isEqualTo(1);
        assertThat(overview.at("/teams/0/connections/0/id").asText())
                .isEqualTo(connection.id().toString());

        assertThat(put(owner, "/v1/teams/" + team + "/owner", "{\"userId\":\"" + member + "\"}")
                        .getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);

        awaitUntil(
                Duration.ofSeconds(5),
                () -> connections.findById(connection.id()).isEmpty());
        assertThat(oauth.revoked()).contains("slack:access-1");
        assertThat(json.readTree(get(owner, "/v1/integrations").getBody())
                        .at("/usage/used")
                        .asInt())
                .as("한도에서 빠진다")
                .isZero();
        assertThat(json.readTree(get(member, "/v1/teams/" + team + "/integrations")
                                .getBody())
                        .get("connections"))
                .isEmpty();
    }

    /** 무료는 내가 모임장인 모임들을 합쳐 연동 2개. 셋째는 인가 창을 열기 전에 막는다. */
    @Test
    void theThirdConnectionAcrossTeamsIsRefused() {
        connect("T1:U1");
        connect("T2:U1");

        ResponseEntity<String> refused = post(owner, "/v1/teams/" + team + "/integrations/slack/authorization", "{}");

        assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.PAYMENT_REQUIRED);
        assertThat(refused.getBody()).contains("INTEGRATION_LIMIT").contains("모든 모임을 합쳐 2개까지");
    }

    private IntegrationConnection connect(String account) {
        IntegrationConnection connection = connections.save(IntegrationConnection.connect(
                owner,
                UUID.fromString(team),
                "slack",
                new IntegrationIdentity(account, null, "Omnime"),
                new IntegrationTokens("access-1", "refresh-1", null, null),
                Instant.now()));
        rooms.replaceAll(connection.id(), List.of(new IntegrationRoom(ROOM, "general")));
        return connection;
    }

    /** 선별을 통과한 방 메시지 하나를 받는 연동 몫으로 저장하고 해석 잡으로 넘긴 뒤 돌린다(워커가 하는 일). 만든 제안 id. */
    private UUID interpretMessage(IntegrationConnection connection, String messageId, String text) {
        Instant now = Instant.now();
        List<AcceptedDelivery> deliveries = storeScreenedMessage.store(
                new ScreeningCandidate(
                        connection.id(), List.of(connection.id()), ROOM, messageId, text, now, now, null),
                0.9f);
        assertThat(deliveries).singleElement().satisfies(delivery -> assertThat(delivery.teamId())
                .isEqualTo(UUID.fromString(team)));
        AcceptedDelivery delivery = deliveries.getFirst();
        InterpretationJob job = new TransactionTemplate(transactionManager).execute(status -> enqueueInterpretation
                .enqueueRoomPosts(
                        delivery.userId(),
                        delivery.providerKey(),
                        new RoomOrigin(
                                delivery.connectionId(),
                                delivery.externalRoomId(),
                                delivery.bundleId(),
                                delivery.teamId()),
                        delivery.messages().stream()
                                .map(message -> InterpretationMessage.posted(
                                        message.text(),
                                        message.occurredAt(),
                                        new RoomPost(message.messageId(), message.speaker())))
                                .toList())
                .orElseThrow());
        runInterpretationJob.run(job.id());
        return jdbc.queryForObject(
                "SELECT interpretation_id FROM interpretation_jobs WHERE id = ?", UUID.class, job.id());
    }

    private List<HttpStatus> acceptAtOnce(UUID proposalId, UUID... people) throws Exception {
        String body =
                """
                {"title":"프로젝트 회의","startAt":"2026-11-12T15:00:00+09:00","endAt":"2026-11-12T16:00:00+09:00",
                 "allDay":false,"timezone":"Asia/Seoul","categoryType":"PLAIN"}
                """;
        ExecutorService pool = Executors.newFixedThreadPool(people.length);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<ResponseEntity<String>>> results = new ArrayList<>();
            for (UUID person : people) {
                results.add(pool.submit(() -> {
                    start.await();
                    return post(person, "/v1/teams/" + team + "/proposals/" + proposalId + "/accept", body);
                }));
            }
            start.countDown();
            List<HttpStatus> outcomes = new ArrayList<>();
            for (Future<ResponseEntity<String>> result : results) {
                outcomes.add(HttpStatus.valueOf(result.get().getStatusCode().value()));
            }
            return outcomes;
        } finally {
            pool.shutdownNow();
        }
    }

    private UUID user() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO users (id, timezone, nickname) VALUES (?, 'Asia/Seoul', ?)",
                id,
                "e2e-" + id.toString().substring(0, 8));
        users.add(id);
        return id;
    }

    private HttpHeaders headers(UUID userId) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(tokenIssuer.issueAccessToken(userId).value());
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }

    private ResponseEntity<String> get(UUID userId, String path) {
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(headers(userId)), String.class);
    }

    private ResponseEntity<String> post(UUID userId, String path, String body) {
        return http.exchange(path, HttpMethod.POST, new HttpEntity<>(body, headers(userId)), String.class);
    }

    private ResponseEntity<String> put(UUID userId, String path, String body) {
        return http.exchange(path, HttpMethod.PUT, new HttpEntity<>(body, headers(userId)), String.class);
    }

    private ResponseEntity<String> patch(UUID userId, String path, String body) {
        return http.exchange(path, HttpMethod.PATCH, new HttpEntity<>(body, headers(userId)), String.class);
    }

    private static void awaitUntil(Duration timeout, BooleanSupplier condition) {
        Instant deadline = Instant.now().plus(timeout);
        while (Instant.now().isBefore(deadline)) {
            if (condition.getAsBoolean()) {
                return;
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(interrupted);
            }
        }
        assertThat(condition.getAsBoolean()).as("condition within " + timeout).isTrue();
    }
}
