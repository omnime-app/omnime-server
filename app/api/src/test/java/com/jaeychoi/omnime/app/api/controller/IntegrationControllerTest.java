package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.jaeychoi.omnime.domain.integration.IntegrationFixture;
import com.jaeychoi.omnime.domain.integration.authorization.CompleteIntegrationAuthorization;
import com.jaeychoi.omnime.domain.integration.authorization.IntegrationQuota;
import com.jaeychoi.omnime.domain.integration.authorization.StartIntegrationAuthorization;
import com.jaeychoi.omnime.domain.integration.connection.ChangeTeamIntegration;
import com.jaeychoi.omnime.domain.integration.connection.DisconnectIntegration;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationAccessTokenRejectedException;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationIdentity;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationOAuthGateway;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationRefreshRejectedException;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationTokens;
import com.jaeychoi.omnime.domain.integration.connection.ListTeamIntegrations;
import com.jaeychoi.omnime.domain.integration.connection.RefreshIntegrationConnection;
import com.jaeychoi.omnime.domain.integration.poll.InMemoryPolledRooms;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProvider;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderKind;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderRepository;
import com.jaeychoi.omnime.domain.integration.provider.ListIntegrationProviders;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoom;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomLookup;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomQuota;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomsUnavailableException;
import com.jaeychoi.omnime.domain.integration.room.ListIntegrationRooms;
import com.jaeychoi.omnime.domain.integration.room.ListSelectedIntegrationRooms;
import com.jaeychoi.omnime.domain.integration.room.ReplaceIntegrationRooms;
import com.jaeychoi.omnime.domain.integration.team.InMemoryIntegrationTeams;
import com.jaeychoi.omnime.domain.integration.team.IntegrationTeam;
import com.jaeychoi.omnime.domain.integration.team.IntegrationTeamStatus;
import com.jaeychoi.omnime.domain.integration.team.IntegrationTeams;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.team.TeamEndedException;
import com.jaeychoi.omnime.domain.team.TeamNotFoundException;
import com.jaeychoi.omnime.domain.team.TeamOwnerOnlyException;
import com.jaeychoi.omnime.domain.team.TeamStatus;

/**
 * 연동 API의 HTTP 계약. 특히 <b>토큰이 응답에 실리지 않는지</b>와, 실패가 어떤 상태 코드로 나뉘는지를
 * 고정한다 — 클라이언트는 "다시 연결하세요"와 "잠시 후 다시"를 이 코드로 구분한다.
 */
class IntegrationControllerTest {

    private static final Instant NOW = Instant.parse("2026-08-29T00:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private final FakeProviders providers = new FakeProviders();
    private final IntegrationFixture.InMemoryAuthorizationRequests requests =
            new IntegrationFixture.InMemoryAuthorizationRequests();
    private final IntegrationFixture.InMemoryConnections connections = new IntegrationFixture.InMemoryConnections();
    private final FakeOAuth oauth = new FakeOAuth();
    private final IntegrationFixture.InMemoryRooms rooms = new IntegrationFixture.InMemoryRooms();
    private final FakeRoomLookup roomLookup = new FakeRoomLookup();

    private static final String APP_RETURN_URI = "omnime://integration-callback";

    /** 콜백이 만들어 낼 신원. 워크스페이스를 바꿔 가며 연동하는 테스트가 여기를 바꾼다. */
    private IntegrationIdentity identity = new IntegrationIdentity("webex-user-1", "a@example.com", null);

    private final RefreshIntegrationConnection refreshIntegrationConnection =
            new RefreshIntegrationConnection(connections, oauth, Duration.ofMinutes(5), CLOCK);

    private final InMemoryIntegrationTeams teamStore = IntegrationFixture.teamOwnedBy(USER_ID);
    private final IntegrationTeams teams = new TeamExceptions(teamStore);
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(new InMemoryScheduleRepository());

    private final ListIntegrationRooms listIntegrationRooms =
            new ListIntegrationRooms(connections, rooms, roomLookup, refreshIntegrationConnection, teams);

    private final IntegrationQuota quota = new IntegrationQuota(connections, 2);

    private final ListTeamIntegrations listTeamIntegrations =
            new ListTeamIntegrations(teams, connections, rooms, quota, new IntegrationRoomQuota(3), CLOCK);

    private final IntegrationController controller = new IntegrationController(
            new ListIntegrationProviders(providers),
            new CompleteIntegrationAuthorization(
                    providers, requests, oauth, (providerKey, idToken) -> identity, connections, quota, teams, CLOCK),
            listTeamIntegrations,
            members);

    private final TeamIntegrationController teamController = new TeamIntegrationController(
            listTeamIntegrations,
            new StartIntegrationAuthorization(
                    providers,
                    requests,
                    () -> "state-1",
                    oauth,
                    connections,
                    quota,
                    teams,
                    Duration.ofMinutes(10),
                    CLOCK),
            new ChangeTeamIntegration(teams, connections, refreshIntegrationConnection),
            new DisconnectIntegration(
                    connections,
                    oauth,
                    teams,
                    refreshIntegrationConnection,
                    new IntegrationFixture.InMemoryMessageSubscriptions(),
                    List.of()),
            listIntegrationRooms,
            new ListSelectedIntegrationRooms(connections, rooms, teams),
            new ReplaceIntegrationRooms(
                    listIntegrationRooms,
                    new IntegrationRoomQuota(3),
                    rooms,
                    connections,
                    refreshIntegrationConnection,
                    new IntegrationFixture.InMemoryMessageSubscriptions(),
                    // 구독 어댑터를 끼우지 않는다. 이 테스트가 지키는 것은 HTTP 경계이고, 등록을
                    // 걸고 푸는 규칙은 ReplaceIntegrationRoomsTest가 따로 고정한다.
                    List.of(),
                    new InMemoryPolledRooms(),
                    teams),
            teams,
            members);

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller, teamController)
            .setCustomArgumentResolvers(new FixedAccessToken(USER_ID, NOW))
            .setControllerAdvice(new ApiExceptionHandler())
            .build();

    @BeforeEach
    void appReturnUri() {
        ReflectionTestUtils.setField(controller, "appReturnUri", APP_RETURN_URI);
    }

    @Test
    void listsTheCatalogWithAvailabilityAndOrder() throws Exception {
        mockMvc.perform(get("/v1/integrations/providers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].key").value("webex"))
                .andExpect(jsonPath("$[0].available").value(true))
                .andExpect(jsonPath("$[0].sortOrder").value(0))
                .andExpect(jsonPath("$[1].key").value("slack"))
                .andExpect(jsonPath("$[1].available").value(false));
    }

    /**
     * <b>kind 없이 부르면 메신저만 온다.</b> 캘린더가 카탈로그에 들어오기 전에 배포된 앱이 파라미터
     * 없이 이 목록을 받아 그대로 "연동하기" 화면에 그린다. 전부 돌려주면 이미 나가 있는 앱의 메신저
     * 목록에 캘린더 행이 끼어들고, 누르는 순간 있지도 않은 OAuth 흐름으로 들어간다.
     */
    @Test
    void listsOnlyMessengersWhenTheCallerDoesNotAskForAKind() throws Exception {
        mockMvc.perform(get("/v1/integrations/providers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[*].key").value(Matchers.contains("webex", "slack")))
                .andExpect(jsonPath("$[*].kind").value(Matchers.everyItem(Matchers.is("MESSENGER"))));
    }

    /** 캘린더 제공자는 같은 카탈로그에 있고 kind로만 열린다. 테이블을 따로 두지 않는다. */
    @Test
    void listsCalendarProvidersOnlyWhenAskedForThatKind() throws Exception {
        mockMvc.perform(get("/v1/integrations/providers").param("kind", "CALENDAR"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].key").value("apple_local"))
                .andExpect(jsonPath("$[0].kind").value("CALENDAR"));
    }

    /**
     * 목록 행에 붙는 제약 문구와 누른 뒤 뜨는 동의 안내는 앱에서 그려지는 자리가 달라 응답에도 따로
     * 실린다. 하나로 합치면 목록에 알럿 문장이 들어가거나 알럿이 한 줄로 줄어 설명을 잃는다.
     */
    @Test
    void carriesTheRequirementNoticeSeparatelyFromTheConsentNotice() throws Exception {
        mockMvc.perform(get("/v1/integrations/providers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].key").value("webex"))
                .andExpect(jsonPath("$[0].requirementNotice").doesNotExist())
                .andExpect(jsonPath("$[1].key").value("slack"))
                .andExpect(jsonPath("$[1].requirementNotice").value("관리자 승인 필요할 수 있음"))
                .andExpect(jsonPath("$[1].consentNotice").value("워크스페이스에 앱이 설치돼요."));
    }

    @Test
    void startingAuthorizationReturnsTheUrlAndStateOnly() throws Exception {
        mockMvc.perform(post("/v1/teams/" + IntegrationFixture.TEAM_ID + "/integrations/webex/authorization"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("state-1"))
                .andExpect(jsonPath("$.authorizeUrl").value(Matchers.containsString("state=state-1")));
    }

    @Test
    void startingAuthorizationForAProviderThatIsNotReadyIsAConflict() throws Exception {
        mockMvc.perform(post("/v1/teams/" + IntegrationFixture.TEAM_ID + "/integrations/slack/authorization"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value(Matchers.containsString("not available yet")));
    }

    /**
     * 상한만큼 붙인 사용자는 인가 창이 열리기 전에 402를 받는다. 앱은 {@code code}로 안내 문구를 고른다.
     */
    @Test
    void startingAuthorizationAtTheIntegrationLimitIsPaymentRequired() throws Exception {
        identity = new IntegrationIdentity("T1:U1", null, "회사");
        authorize();
        identity = new IntegrationIdentity("T2:U1", null, "사이드");
        authorize();

        mockMvc.perform(post("/v1/teams/" + IntegrationFixture.TEAM_ID + "/integrations/webex/authorization"))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.code").value("INTEGRATION_LIMIT"));
        assertThat(requests.saved).as("인가 창을 열 state를 만들지 않는다").isEmpty();
    }

    @Test
    void startingAuthorizationForAnUnknownProviderIsNotFound() throws Exception {
        mockMvc.perform(post("/v1/teams/" + IntegrationFixture.TEAM_ID + "/integrations/telegram/authorization"))
                .andExpect(status().isNotFound());
    }

    /** 실패해도 앱으로 돌려보낸다. 브라우저에 에러를 남기면 사용자가 빠져나올 방법이 없다. */
    @Test
    void aCallbackWithAnUnknownStateStillReturnsToTheApp() throws Exception {
        mockMvc.perform(callback("code-1", "never-issued"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", APP_RETURN_URI + "?status=failed"));
    }

    @Test
    void aDeniedCallbackTellsTheAppTheUserRefused() throws Exception {
        mockMvc.perform(get("/v1/integrations/webex/callback").param("error", "access_denied"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", APP_RETURN_URI + "?status=denied"));
    }

    /** 인증 코드는 서버에만 머문다. 앱으로 돌아가는 것은 결과와 방금 만든 연동의 id뿐이다. */
    @Test
    void aSuccessfulCallbackCarriesTheStatusAndTheConnectionIdOnly() throws Exception {
        mockMvc.perform(post("/v1/teams/" + IntegrationFixture.TEAM_ID + "/integrations/webex/authorization"))
                .andExpect(status().isOk());

        String location = locationOf(callback("code-1", "state-1"));

        assertThat(connections.saved).hasSize(1);
        UUID connectionId = connections.saved.values().iterator().next().id();
        assertThat(location)
                .isEqualTo(APP_RETURN_URI + "?status=connected&connectionId=" + connectionId + "&teamId="
                        + IntegrationFixture.TEAM_ID);
    }

    /**
     * 한 제공자에 계정을 여러 개 붙일 수 있으므로 앱은 "그 제공자의 첫 번째 연결"을 고를 수 없다.
     * 개인 계정이 이미 있는 상태에서 회사 계정을 붙이면 콜백은 <b>방금 만든</b> 연동을 가리켜야 한다.
     */
    @Test
    void aSuccessfulCallbackNamesTheConnectionItJustCreatedNotTheProvidersFirstOne() throws Exception {
        identity = new IntegrationIdentity("T1:U1", null, "개인");
        authorize();
        identity = new IntegrationIdentity("T2:U1", null, "회사");
        mockMvc.perform(post("/v1/teams/" + IntegrationFixture.TEAM_ID + "/integrations/webex/authorization"))
                .andExpect(status().isOk());

        String location = locationOf(callback("code-1", "state-1"));

        List<IntegrationConnection> all = List.copyOf(connections.saved.values());
        assertThat(all).hasSize(2);
        assertThat(location)
                .as("앞서 붙인 개인 계정이 아니라 방금 붙인 회사 계정을 가리켜야 한다")
                .isEqualTo(APP_RETURN_URI + "?status=connected&connectionId="
                        + all.get(1).id() + "&teamId=" + IntegrationFixture.TEAM_ID)
                .doesNotContain(all.get(0).id().toString());
    }

    /** 실패에는 가리킬 연동이 없다. 빈 값이라도 실으면 앱이 그것을 열려고 한다. */
    @Test
    void aCallbackThatCreatedNothingCarriesNoConnectionId() throws Exception {
        assertThat(locationOf(get("/v1/integrations/webex/callback").param("error", "access_denied")))
                .isEqualTo(APP_RETURN_URI + "?status=denied");
        assertThat(locationOf(get("/v1/integrations/webex/callback").param("error", "invalid_scope")))
                .isEqualTo(APP_RETURN_URI + "?status=failed&reason=invalid_scope");
        assertThat(locationOf(callback("code-1", "never-issued"))).isEqualTo(APP_RETURN_URI + "?status=failed");
    }

    /**
     * 시작을 통과한 뒤 완료 자리에서 연동 수 상한에 걸리면 이유를 실어 돌려보낸다. 없으면 앱은
     * "연동하지 못했어요"만 말할 수 있고, 사용자는 다시 시도해도 같다는 것을 모른다.
     */
    @Test
    void aCallbackThatHitsTheIntegrationLimitCarriesTheReason() throws Exception {
        identity = new IntegrationIdentity("T1:U1", null, "회사");
        authorize();
        mockMvc.perform(post("/v1/teams/" + IntegrationFixture.TEAM_ID + "/integrations/webex/authorization"))
                .andExpect(status().isOk());
        // 시작과 완료 사이에 다른 경로로 연동이 하나 더 붙었다.
        connections.save(IntegrationConnection.connect(
                USER_ID,
                IntegrationFixture.TEAM_ID,
                "webex",
                new IntegrationIdentity("T2:U1", null, "사이드"),
                new IntegrationTokens("access-1", "refresh-1", Duration.ofDays(14), Duration.ofDays(90)),
                NOW));
        identity = new IntegrationIdentity("T3:U1", null, "세 번째");

        assertThat(locationOf(callback("code-1", "state-1")))
                .isEqualTo(APP_RETURN_URI + "?status=failed&reason=INTEGRATION_LIMIT");
        assertThat(connections.saved).hasSize(2);
    }

    @Test
    void aRejectedRefreshTokenAsksTheUserToReconnect() throws Exception {
        UUID connectionId = connections
                .save(IntegrationConnection.connect(
                        USER_ID,
                        IntegrationFixture.TEAM_ID,
                        "webex",
                        new IntegrationIdentity("webex-user-1", "a@example.com", null),
                        new IntegrationTokens("access-1", "refresh-1", Duration.ZERO, Duration.ofDays(90)),
                        NOW))
                .id();
        oauth.refreshFailure = new IntegrationRefreshRejectedException("invalid_grant");

        mockMvc.perform(post("/v1/teams/" + IntegrationFixture.TEAM_ID + "/integrations/" + connectionId + "/refresh"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(Matchers.containsString("needs to be reconnected")));

        mockMvc.perform(get("/v1/integrations"))
                .andExpect(jsonPath("$.teams[0].connections[0].status").value("NEEDS_RECONSENT"));
    }

    @Test
    void disconnectingRemovesTheConnection() throws Exception {
        UUID connectionId = connect().id();

        mockMvc.perform(delete("/v1/teams/" + IntegrationFixture.TEAM_ID + "/integrations/" + connectionId))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/v1/integrations"))
                .andExpect(jsonPath("$.teams[0].connections").isEmpty());
        mockMvc.perform(delete("/v1/teams/" + IntegrationFixture.TEAM_ID + "/integrations/" + connectionId))
                .andExpect(status().isNotFound());
    }

    /**
     * 카탈로그가 다중 연결 가능 여부를 들고 있어야 앱이 "연동하기"와 "계정 추가"를 구분해 그린다.
     * 앱에 하드코딩하면 제공자가 늘 때마다 앱을 다시 내야 한다.
     */
    @Test
    void tellsTheAppWhichProvidersCanBeConnectedMoreThanOnce() throws Exception {
        mockMvc.perform(get("/v1/integrations/providers"))
                .andExpect(jsonPath("$[0].key").value("webex"))
                .andExpect(jsonPath("$[1].key").value("slack"))
                .andExpect(jsonPath("$[1].key").value("slack"));
    }

    /**
     * Slack 토큰은 워크스페이스 하나에만 통한다. 계정을 보지 않고 제공자만 보면 두 번째 워크스페이스가
     * 첫 번째를 덮어쓰고, 앞의 워크스페이스는 읽을 방법이 사라진다.
     */
    @Test
    void keepsEachWorkspaceAsItsOwnConnection() throws Exception {
        identity = new IntegrationIdentity("T1:U1", null, "회사");
        authorize();
        identity = new IntegrationIdentity("T2:U1", null, "사이드");
        authorize();

        mockMvc.perform(get("/v1/integrations"))
                .andExpect(jsonPath("$.teams[0].connections.length()").value(2))
                .andExpect(jsonPath("$.teams[0].connections[0].accountLabel").value("회사"))
                .andExpect(jsonPath("$.teams[0].connections[1].accountLabel").value("사이드"));
    }

    /** 같은 워크스페이스를 다시 연동하면 행이 늘지 않고 토큰만 갈린다. */
    @Test
    void replacesTheSameWorkspaceInsteadOfAddingARow() throws Exception {
        identity = new IntegrationIdentity("T1:U1", null, "회사");
        authorize();
        UUID first = connections.saved.values().iterator().next().id();

        authorize();

        mockMvc.perform(get("/v1/integrations"))
                .andExpect(jsonPath("$.teams[0].connections.length()").value(1))
                .andExpect(jsonPath("$.teams[0].connections[0].id").value(first.toString()));
    }

    /** 하나를 끊어도 다른 워크스페이스는 남아야 한다. */
    @Test
    void disconnectingOneWorkspaceLeavesTheOthers() throws Exception {
        identity = new IntegrationIdentity("T1:U1", null, "회사");
        authorize();
        UUID first = connections.saved.values().iterator().next().id();
        identity = new IntegrationIdentity("T2:U1", null, "사이드");
        authorize();

        mockMvc.perform(delete("/v1/teams/" + IntegrationFixture.TEAM_ID + "/integrations/" + first))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/v1/integrations"))
                .andExpect(jsonPath("$.teams[0].connections.length()").value(1))
                .andExpect(jsonPath("$.teams[0].connections[0].accountLabel").value("사이드"));
    }

    /** 목록과 선택 상태를 함께 준다. 나누면 클라이언트가 두 번 조회하고 그 사이에 어긋난다. */
    @Test
    void marksWhichRoomsTheUserHasAlreadyChosen() throws Exception {
        UUID connectionId = connect().id();
        roomLookup.rooms = List.of(new IntegrationRoom("room-1", "Sprint 0"), new IntegrationRoom("room-2", "잡담"));
        rooms.replaceAll(connectionId, List.of(new IntegrationRoom("room-2", "잡담")));

        mockMvc.perform(get("/v1/teams/" + IntegrationFixture.TEAM_ID + "/integrations/" + connectionId
                        + "/rooms/available"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].externalRoomId").value("room-1"))
                .andExpect(jsonPath("$[0].name").value("Sprint 0"))
                .andExpect(jsonPath("$[0].selected").value(false))
                .andExpect(jsonPath("$[1].externalRoomId").value("room-2"))
                .andExpect(jsonPath("$[1].selected").value(true));
    }

    /** 전체 교체다. 빈 배열을 보내면 고른 것이 하나도 남지 않아야 한다. */
    @Test
    void replacingWithAnEmptyListClearsEveryChoice() throws Exception {
        UUID connectionId = connect().id();
        roomLookup.rooms = List.of(new IntegrationRoom("room-1", "Sprint 0"));
        rooms.replaceAll(connectionId, List.of(new IntegrationRoom("room-1", "Sprint 0")));

        mockMvc.perform(put("/v1/teams/" + IntegrationFixture.TEAM_ID + "/integrations/" + connectionId + "/rooms")
                        .contentType("application/json")
                        .content("{\"externalRoomIds\":[]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].selected").value(false));

        assertThat(rooms.byConnection.get(connectionId)).isEmpty();
    }

    /** 이름은 요청이 아니라 제공자 목록에서 가져온다. 클라이언트가 보낸 문자열을 믿으면 아무거나 들어간다. */
    @Test
    void storesTheRoomNameTheProviderReturned() throws Exception {
        UUID connectionId = connect().id();
        roomLookup.rooms = List.of(new IntegrationRoom("room-1", "Sprint 0"));

        mockMvc.perform(put("/v1/teams/" + IntegrationFixture.TEAM_ID + "/integrations/" + connectionId + "/rooms")
                        .contentType("application/json")
                        .content("{\"externalRoomIds\":[\"room-1\",\"never-heard-of-it\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].selected").value(true));

        assertThat(rooms.byConnection.get(connectionId))
                .as("제공자가 주지 않은 id는 이름을 알 수 없어 저장할 수도 없다")
                .containsExactly(new IntegrationRoom("room-1", "Sprint 0"));
    }

    /**
     * 방 수 상한은 연동 수 상한과 같은 402다. 앱은 {@code code}로 안내 문구를 고르므로 그 값이 계약이다.
     * 제공자에게 묻기 전에 막으므로 제공자가 흔들려도 답이 같다.
     */
    @Test
    void choosingMoreRoomsThanTheLimitIsPaymentRequired() throws Exception {
        UUID connectionId = connect().id();
        roomLookup.failure = new IntegrationRoomsUnavailableException("must not be asked");

        mockMvc.perform(put("/v1/teams/" + IntegrationFixture.TEAM_ID + "/integrations/" + connectionId + "/rooms")
                        .contentType("application/json")
                        .content("{\"externalRoomIds\":[\"room-1\",\"room-2\",\"room-3\",\"room-4\"]}"))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.status").value(402))
                .andExpect(jsonPath("$.code").value("INTEGRATION_ROOM_LIMIT"))
                .andExpect(jsonPath("$.message").value("연동마다 대화방을 최대 3개까지 선택할 수 있어요."));
    }

    /** 빈 문자열이나 null이 섞인 요청은 저장에 닿기 전에 막는다. 그런 id는 어떤 방도 가리키지 않는다. */
    @Test
    void refusesARoomSelectionWithAnEmptyId() throws Exception {
        UUID connectionId = connect().id();

        mockMvc.perform(put("/v1/teams/" + IntegrationFixture.TEAM_ID + "/integrations/" + connectionId + "/rooms")
                        .contentType("application/json")
                        .content("{\"externalRoomIds\":[\"\"]}"))
                .andExpect(status().isBadRequest());
    }

    /** 제공자가 토큰을 거절하면 다시 시도해도 같은 답이다. 재동의 상태로 내리고 409를 준다. */
    @Test
    void aRejectedAccessTokenAsksTheUserToReconnect() throws Exception {
        UUID connectionId = connect().id();
        roomLookup.failure = new IntegrationAccessTokenRejectedException("webex rejected the access token with 401");

        mockMvc.perform(get("/v1/teams/" + IntegrationFixture.TEAM_ID + "/integrations/" + connectionId
                        + "/rooms/available"))
                .andExpect(status().isConflict());

        mockMvc.perform(get("/v1/integrations"))
                .andExpect(jsonPath("$.teams[0].connections[0].status").value("NEEDS_RECONSENT"));
    }

    /** 제공자가 잠깐 흔들린 것뿐이다. 502로 알리고 연동 상태는 건드리지 않는다. */
    @Test
    void anUpstreamFailureLeavesTheConnectionAlone() throws Exception {
        UUID connectionId = connect().id();
        roomLookup.failure = new IntegrationRoomsUnavailableException("webex room endpoint answered 503");

        mockMvc.perform(get("/v1/teams/" + IntegrationFixture.TEAM_ID + "/integrations/" + connectionId
                        + "/rooms/available"))
                .andExpect(status().isBadGateway());

        mockMvc.perform(get("/v1/integrations"))
                .andExpect(jsonPath("$.teams[0].connections[0].status").value("CONNECTED"));
    }

    private String locationOf(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request)
            throws Exception {
        return mockMvc.perform(request)
                .andExpect(status().isFound())
                .andReturn()
                .getResponse()
                .getHeader("Location");
    }

    private void authorize() throws Exception {
        mockMvc.perform(post("/v1/teams/" + IntegrationFixture.TEAM_ID + "/integrations/webex/authorization"))
                .andExpect(status().isOk());
        mockMvc.perform(callback("code-1", "state-1")).andExpect(status().isFound());
    }

    private IntegrationConnection connect() {
        return connections.save(IntegrationConnection.connect(
                USER_ID,
                IntegrationFixture.TEAM_ID,
                "webex",
                new IntegrationIdentity("webex-user-1", "a@example.com", null),
                new IntegrationTokens("access-1", "refresh-1", Duration.ofDays(14), Duration.ofDays(90)),
                NOW));
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder callback(
            String code, String state) {
        return get("/v1/integrations/webex/callback").param("code", code).param("state", state);
    }

    // ---- 모임 연동 ----

    /** 멤버는 보기만 한다 — 붙이기·방 고르기·반영 방식·해제는 403 TEAM_OWNER_ONLY. 보는 것은 된다. */
    @Test
    void membersCanLookButNotManage() throws Exception {
        UUID member = UUID.randomUUID();
        teamStore.join(IntegrationFixture.TEAM_ID, member);
        UUID connectionId = connect().id();
        rooms.replaceAll(connectionId, List.of(new IntegrationRoom("room-1", "general")));
        MockMvc asMember = asUser(member);

        asMember.perform(get("/v1/teams/" + IntegrationFixture.TEAM_ID + "/integrations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.connections[0].rooms[0].name").value("general"))
                .andExpect(jsonPath("$.connections[0].automationMode").doesNotExist())
                .andExpect(jsonPath("$.connections[0].email").doesNotExist())
                .andExpect(jsonPath("$.connections[0].connectedBy.userId").value(USER_ID.toString()));
        asMember.perform(get("/v1/teams/" + IntegrationFixture.TEAM_ID + "/integrations/" + connectionId + "/rooms"))
                .andExpect(status().isOk());
        asMember.perform(post("/v1/teams/" + IntegrationFixture.TEAM_ID + "/integrations/webex/authorization"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TEAM_OWNER_ONLY"));
        asMember.perform(delete("/v1/teams/" + IntegrationFixture.TEAM_ID + "/integrations/" + connectionId))
                .andExpect(status().isForbidden());
        asMember.perform(patch("/v1/teams/" + IntegrationFixture.TEAM_ID + "/integrations/" + connectionId)
                        .contentType("application/json")
                        .content("{\"automationMode\":\"AUTOMATIC\"}"))
                .andExpect(status().isForbidden());
        assertThat(connections.saved).hasSize(1);
    }

    @Test
    void outsidersAreNotFound() throws Exception {
        asUser(UUID.randomUUID())
                .perform(get("/v1/teams/" + IntegrationFixture.TEAM_ID + "/integrations"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TEAM_NOT_FOUND"));
    }

    @Test
    void anEndedTeamCannotConnect() throws Exception {
        teamStore.status(IntegrationFixture.TEAM_ID, IntegrationTeamStatus.ARCHIVED);

        mockMvc.perform(post("/v1/teams/" + IntegrationFixture.TEAM_ID + "/integrations/webex/authorization"))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.code").value("TEAM_ENDED"));
    }

    /** 로그인하는 사이 모임장을 넘겼으면 콜백은 이유를 실어 앱으로 돌려보낸다. */
    @Test
    void aCallbackAfterTheOwnerChangedCarriesTheReason() throws Exception {
        mockMvc.perform(post("/v1/teams/" + IntegrationFixture.TEAM_ID + "/integrations/webex/authorization"))
                .andExpect(status().isOk());
        teamStore.transfer(IntegrationFixture.TEAM_ID, UUID.randomUUID());

        assertThat(locationOf(callback("code-1", "state-1")))
                .isEqualTo(APP_RETURN_URI + "?status=failed&reason=TEAM_OWNER_ONLY");
        assertThat(connections.saved).isEmpty();
    }

    @Test
    void theOwnerSwitchesTheModeAndSeesIt() throws Exception {
        UUID connectionId = connect().id();

        mockMvc.perform(patch("/v1/teams/" + IntegrationFixture.TEAM_ID + "/integrations/" + connectionId)
                        .contentType("application/json")
                        .content("{\"automationMode\":\"AUTOMATIC\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.automationMode").value("AUTOMATIC"));
        mockMvc.perform(get("/v1/integrations"))
                .andExpect(jsonPath("$.usage.used").value(1))
                .andExpect(jsonPath("$.usage.limit").value(2))
                .andExpect(jsonPath("$.usage.roomsPerIntegration").value(3))
                .andExpect(jsonPath("$.teams[0].teamId").value(IntegrationFixture.TEAM_ID.toString()))
                .andExpect(jsonPath("$.teams[0].status").value("ACTIVE"))
                .andExpect(jsonPath("$.teams[0].connections[0].automationMode").value("AUTOMATIC"));
    }

    /** 경로의 모임과 연동의 모임이 다르면 없는 연동이다. */
    @Test
    void aConnectionOfAnotherTeamIsNotFoundUnderThisTeam() throws Exception {
        UUID otherTeam = UUID.randomUUID();
        teamStore.add(otherTeam, USER_ID, IntegrationTeamStatus.ACTIVE);
        UUID connectionId = connect().id();

        mockMvc.perform(delete("/v1/teams/" + otherTeam + "/integrations/" + connectionId))
                .andExpect(status().isNotFound());
    }

    private MockMvc asUser(UUID userId) {
        return MockMvcBuilders.standaloneSetup(controller, teamController)
                .setCustomArgumentResolvers(new FixedAccessToken(userId, NOW))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    /** 실제 구현처럼 모임 쪽 예외로 옮긴다 — 응답 코드가 모임 화면과 같아야 한다. */
    private static final class TeamExceptions implements IntegrationTeams {

        private final InMemoryIntegrationTeams delegate;

        private TeamExceptions(InMemoryIntegrationTeams delegate) {
            this.delegate = delegate;
        }

        @Override
        public <T> T asActiveOwner(UUID userId, UUID teamId, java.util.function.Supplier<T> work) {
            return translate(teamId, () -> delegate.asActiveOwner(userId, teamId, work));
        }

        @Override
        public IntegrationTeam requireActiveOwner(UUID userId, UUID teamId) {
            return translate(teamId, () -> delegate.requireActiveOwner(userId, teamId));
        }

        @Override
        public IntegrationTeam requireOwner(UUID userId, UUID teamId) {
            return translate(teamId, () -> delegate.requireOwner(userId, teamId));
        }

        @Override
        public IntegrationTeam requireMember(UUID userId, UUID teamId) {
            return translate(teamId, () -> delegate.requireMember(userId, teamId));
        }

        @Override
        public List<IntegrationTeam> ownedBy(UUID userId) {
            return delegate.ownedBy(userId);
        }

        private static <T> T translate(UUID teamId, java.util.function.Supplier<T> work) {
            try {
                return work.get();
            } catch (InMemoryIntegrationTeams.NotVisible notVisible) {
                throw new TeamNotFoundException(teamId);
            } catch (InMemoryIntegrationTeams.NotOwner notOwner) {
                throw new TeamOwnerOnlyException(teamId);
            } catch (InMemoryIntegrationTeams.NotActive notActive) {
                throw new TeamEndedException(teamId, TeamStatus.ARCHIVED);
            }
        }
    }

    private static final class FakeProviders implements IntegrationProviderRepository {

        private final Map<String, IntegrationProvider> byKey = new LinkedHashMap<>();

        private FakeProviders() {
            byKey.put(
                    "webex",
                    new IntegrationProvider(
                            "webex", IntegrationProviderKind.MESSENGER, "Webex", null, true, null, null, 0));
            byKey.put(
                    "slack",
                    new IntegrationProvider(
                            "slack",
                            IntegrationProviderKind.MESSENGER,
                            "Slack",
                            null,
                            false,
                            "워크스페이스에 앱이 설치돼요.",
                            "관리자 승인 필요할 수 있음",
                            1));
            byKey.put(
                    "apple_local",
                    new IntegrationProvider(
                            "apple_local", IntegrationProviderKind.CALENDAR, "Apple 캘린더", null, true, null, null, 10));
        }

        @Override
        public List<IntegrationProvider> findAllByKind(IntegrationProviderKind kind) {
            return byKey.values().stream()
                    .filter(provider -> provider.kind() == kind)
                    .toList();
        }

        @Override
        public Optional<IntegrationProvider> findByKey(String key) {
            return Optional.ofNullable(byKey.get(key));
        }
    }

    private static final class FakeRoomLookup implements IntegrationRoomLookup {

        private List<IntegrationRoom> rooms = List.of();
        private RuntimeException failure;

        @Override
        public List<IntegrationRoom> lookup(IntegrationConnection connection) {
            if (failure != null) {
                throw failure;
            }
            return rooms;
        }
    }

    private static final class FakeOAuth implements IntegrationOAuthGateway {

        private RuntimeException refreshFailure;

        @Override
        public URI authorizeUrl(String providerKey, String state) {
            return URI.create("https://example.com/authorize?state=" + state);
        }

        @Override
        public IntegrationTokens exchangeCode(String providerKey, String code) {
            return new IntegrationTokens("access-1", "refresh-1", Duration.ofDays(14), Duration.ofDays(90));
        }

        @Override
        public IntegrationTokens refresh(String providerKey, String refreshToken) {
            if (refreshFailure != null) {
                throw refreshFailure;
            }
            return new IntegrationTokens("access-2", "refresh-2", Duration.ofDays(14), Duration.ofDays(90));
        }

        @Override
        public void revoke(String providerKey, String accessToken) {}
    }
}
