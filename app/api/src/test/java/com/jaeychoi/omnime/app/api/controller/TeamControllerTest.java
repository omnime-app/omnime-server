package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasLength;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.jaeychoi.omnime.app.api.config.TeamProperties;
import com.jaeychoi.omnime.domain.asset.Asset;
import com.jaeychoi.omnime.domain.asset.AssetType;
import com.jaeychoi.omnime.domain.asset.GetAssetReadUrl;
import com.jaeychoi.omnime.domain.asset.InMemoryAssetReadUrlCache;
import com.jaeychoi.omnime.domain.asset.InMemoryAssetRepository;
import com.jaeychoi.omnime.domain.asset.StubAssetStorage;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.team.InMemoryTeams;
import com.jaeychoi.omnime.domain.team.TeamAllowance;
import com.jaeychoi.omnime.domain.team.TeamAllowances;
import com.jaeychoi.omnime.domain.team.TeamEvents;
import com.jaeychoi.omnime.domain.team.TeamFixtures;
import com.jaeychoi.omnime.domain.team.integration.TeamIntegrations;
import com.jaeychoi.omnime.domain.team.invite.GetTeamInvite;
import com.jaeychoi.omnime.domain.team.invite.InMemoryInviteCodeAttempts;
import com.jaeychoi.omnime.domain.team.invite.RenewTeamInvite;
import com.jaeychoi.omnime.domain.team.invite.RevokeTeamInvite;
import com.jaeychoi.omnime.domain.team.join.AcceptJoinRequest;
import com.jaeychoi.omnime.domain.team.join.CancelJoinRequest;
import com.jaeychoi.omnime.domain.team.join.DeclineJoinRequest;
import com.jaeychoi.omnime.domain.team.join.JoinTeam;
import com.jaeychoi.omnime.domain.team.join.ListJoinRequests;
import com.jaeychoi.omnime.domain.team.join.ResolveTeamInvite;
import com.jaeychoi.omnime.domain.team.manage.CreateTeam;
import com.jaeychoi.omnime.domain.team.manage.DeleteTeam;
import com.jaeychoi.omnime.domain.team.manage.EditTeam;
import com.jaeychoi.omnime.domain.team.manage.KickTeamMember;
import com.jaeychoi.omnime.domain.team.manage.LeaveTeam;
import com.jaeychoi.omnime.domain.team.manage.ListTeamMembers;
import com.jaeychoi.omnime.domain.team.manage.PreviewLeaveTeam;
import com.jaeychoi.omnime.domain.team.manage.RestoreTeam;
import com.jaeychoi.omnime.domain.team.manage.TransferTeamOwnership;
import com.jaeychoi.omnime.domain.team.schedule.LeaveOutlook;
import com.jaeychoi.omnime.domain.team.schedule.NextTeamSchedule;
import com.jaeychoi.omnime.domain.team.schedule.RecordingTeamSchedules;
import com.jaeychoi.omnime.domain.team.schedule.ScheduleHandover;
import com.jaeychoi.omnime.domain.team.schedule.TeamScheduleGlance;
import com.jaeychoi.omnime.domain.team.schedule.TeamSchedules;
import com.jaeychoi.omnime.domain.team.schedule.UpcomingTeamSchedule;
import com.jaeychoi.omnime.domain.team.view.GetTeam;
import com.jaeychoi.omnime.domain.team.view.ListMyTeams;
import com.jaeychoi.omnime.domain.user.account.Nickname;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;

/**
 * 모임 API의 HTTP 계약 — 만들기 → 초대 → 들어가기(바로·신청 받기), 꽉 찬 모임의 409, 모임 수 한도의 402, 미리보기의
 * {@code blockedReason}, 틀린 코드의 429, 모임장만의 403, 멤버이 아닌 사람의 404, 모임장 나가기의 409, 삭제·되살리기. 규칙 자체는
 * {@code domain:team}의 시험이 본다.
 */
class TeamControllerTest {

    private static final Instant NOW = Instant.parse("2026-10-04T03:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID FRIEND = UUID.randomUUID();
    private static final UUID LATE = UUID.randomUUID();
    private static final UUID STRANGER = UUID.randomUUID();
    private static final ObjectMapper JSON = new ObjectMapper();

    private final InMemoryTeams teams = new InMemoryTeams();
    private final Map<UUID, TeamAllowance> limits = new HashMap<>();
    private final TeamAllowances allowances = userId -> limits.getOrDefault(userId, new TeamAllowance(5, 10));
    private final InMemoryInviteCodeAttempts codeAttempts = new InMemoryInviteCodeAttempts(10);
    private final InMemoryAssetRepository assets = new InMemoryAssetRepository();
    private final InMemoryScheduleMembers people = new InMemoryScheduleMembers(new InMemoryScheduleRepository());
    private final InMemoryUsers users = new InMemoryUsers();
    private final GetAssetReadUrl readUrls =
            new GetAssetReadUrl(assets, new StubAssetStorage(), new InMemoryAssetReadUrlCache());
    private final TeamLookups lookups = new TeamLookups(
            assets,
            readUrls,
            people,
            new TeamProperties(new TeamProperties.Invite("https://omnime.p-e.kr/t/", "unused"), null, null, null),
            new PeoplePhotos(users, readUrls));

    private final RecordingTeamSchedules schedules = new RecordingTeamSchedules();
    private final GetTeam getTeam = new GetTeam(teams, allowances, schedules);
    private final GetTeamInvite getTeamInvite = new GetTeamInvite(teams, allowances, CLOCK);
    private final TeamController teamController = new TeamController(
            new CreateTeam(teams, allowances, TeamFixtures.DIGEST, CLOCK),
            new ListMyTeams(teams, allowances, schedules),
            getTeam,
            new EditTeam(teams, allowances, TeamSchedules.NONE, TeamEvents.NONE, CLOCK),
            new DeleteTeam(teams, TeamSchedules.NONE, TeamEvents.NONE, CLOCK),
            new RestoreTeam(teams, allowances, TeamSchedules.NONE, TeamEvents.NONE, TeamIntegrations.NONE, CLOCK),
            new LeaveTeam(teams, TeamSchedules.NONE, TeamEvents.NONE, CLOCK),
            new PreviewLeaveTeam(teams, schedules),
            new ListTeamMembers(teams),
            new KickTeamMember(teams, TeamSchedules.NONE, TeamEvents.NONE, CLOCK),
            new TransferTeamOwnership(teams, TeamEvents.NONE, TeamIntegrations.NONE, CLOCK),
            getTeamInvite,
            lookups,
            TestGuards.allowing(),
            TestLenses.none());
    private final TeamInviteController inviteController = new TeamInviteController(
            getTeamInvite,
            new RenewTeamInvite(teams, allowances, TeamFixtures.DIGEST, CLOCK),
            new RevokeTeamInvite(teams, CLOCK),
            new ResolveTeamInvite(teams, allowances, TeamFixtures.DIGEST, codeAttempts, schedules, CLOCK),
            new JoinTeam(teams, allowances, TeamFixtures.DIGEST, codeAttempts, TeamEvents.NONE, CLOCK),
            lookups);
    private final TeamJoinRequestController joinRequestController = new TeamJoinRequestController(
            new ListJoinRequests(teams),
            new AcceptJoinRequest(teams, allowances, TeamEvents.NONE, CLOCK),
            new DeclineJoinRequest(teams, TeamEvents.NONE, CLOCK),
            new CancelJoinRequest(teams, CLOCK),
            lookups);

    {
        people.nicknames.put(OWNER, "재용");
        people.nicknames.put(FRIEND, "민수");
    }

    /** 모임 이름·설명은 초대 미리보기로 모르는 사람에게도 보인다. 금칙어가 있으면 만들지 않는다. */
    @Test
    void aTeamNameOrDescriptionWithABannedWordIsRejected() throws Exception {
        MockMvc banned = MockMvcBuilders.standaloneSetup(new TeamController(
                        new CreateTeam(teams, allowances, TeamFixtures.DIGEST, CLOCK),
                        new ListMyTeams(teams, allowances, schedules),
                        getTeam,
                        new EditTeam(teams, allowances, TeamSchedules.NONE, TeamEvents.NONE, CLOCK),
                        new DeleteTeam(teams, TeamSchedules.NONE, TeamEvents.NONE, CLOCK),
                        new RestoreTeam(
                                teams, allowances, TeamSchedules.NONE, TeamEvents.NONE, TeamIntegrations.NONE, CLOCK),
                        new LeaveTeam(teams, TeamSchedules.NONE, TeamEvents.NONE, CLOCK),
                        new PreviewLeaveTeam(teams, schedules),
                        new ListTeamMembers(teams),
                        new KickTeamMember(teams, TeamSchedules.NONE, TeamEvents.NONE, CLOCK),
                        new TransferTeamOwnership(teams, TeamEvents.NONE, TeamIntegrations.NONE, CLOCK),
                        getTeamInvite,
                        lookups,
                        TestGuards.banning("바카라"),
                        TestLenses.none()))
                .setCustomArgumentResolvers(new FixedAccessToken(OWNER, NOW))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();

        banned.perform(post("/v1/teams")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"바 카 라 모임\", \"color\": \"#FF8A00\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CONTENT_NOT_ALLOWED"))
                .andExpect(jsonPath("$.details[0].field").value("name"));
        banned.perform(post("/v1/teams")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"등산\", \"description\": \"BACCARAT 아님 바카라\", \"color\": \"#FF8A00\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.details[0].field").value("description"));
        assertThat(teams.teamsOf(OWNER)).isEmpty();
    }

    @Test
    void createsATeamWithItsInviteAndLetsAFriendJoinRightAwayWithTheLink() throws Exception {
        JsonNode created = create(OWNER, "{\"name\": \" 주말 등산 \", \"color\": \"#FF8A00\", \"joinPolicy\": \"AUTO\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.team.name").value("주말 등산"))
                .andExpect(jsonPath("$.team.myRole").value("OWNER"))
                .andExpect(jsonPath("$.team.visibility").value("PRIVATE"))
                .andExpect(jsonPath("$.team.status").value("ACTIVE"))
                .andExpect(jsonPath("$.team.memberCount").value(1))
                .andExpect(jsonPath("$.team.maxMembers").value(10))
                .andExpect(jsonPath("$.team.pendingRequestCount").value(0))
                .andExpect(jsonPath("$.invite.url", startsWith("https://omnime.p-e.kr/t/")))
                .andExpect(jsonPath("$.invite.code", hasLength(6)))
                .andExpect(jsonPath("$.invite.live").value(true))
                .andExpect(jsonPath("$.invite.expiresAt").value("2026-10-11T03:00:00Z"))
                .andExpect(jsonPath("$.invite.seatsLeft").value(9))
                .andReturn()
                .getResponse()
                .getContentAsString()
                .transform(TeamControllerTest::read);
        String teamId = created.at("/team/id").asText();

        join(FRIEND, token(created))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.teamId").value(teamId))
                .andExpect(jsonPath("$.outcome").value("JOINED"));

        as(FRIEND)
                .perform(get("/v1/teams"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.teams[0].id").value(teamId))
                .andExpect(jsonPath("$.teams[0].myRole").value("MEMBER"))
                .andExpect(jsonPath("$.teams[0].memberCount").value(2))
                .andExpect(jsonPath("$.teams[0].pendingRequestCount").doesNotExist())
                .andExpect(jsonPath("$.limits.maxTeams").value(5))
                .andExpect(jsonPath("$.limits.used").value(1));
        as(FRIEND)
                .perform(get("/v1/teams/{id}/members", teamId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].userId").value(OWNER.toString()))
                .andExpect(jsonPath("$[0].name").value("재용"))
                .andExpect(jsonPath("$[0].role").value("OWNER"))
                .andExpect(jsonPath("$[0].isMe").value(false))
                .andExpect(jsonPath("$[1].isMe").value(true));
        as(OWNER)
                .perform(get("/v1/teams/{id}/invite", teamId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.joinedCount").value(1))
                .andExpect(jsonPath("$.seatsLeft").value(8));
    }

    @Test
    void showsEachTeamsNextScheduleAndPendingApplicationsInTheListAndTheDetail() throws Exception {
        String withSchedule = createTeam(OWNER, "AUTO").at("/team/id").asText();
        String empty = createTeam(OWNER, "AUTO").at("/team/id").asText();
        UUID scheduleId = UUID.randomUUID();
        schedules.glance(
                UUID.fromString(withSchedule),
                new TeamScheduleGlance(
                        Optional.of(new NextTeamSchedule(
                                scheduleId,
                                "디자인 리뷰",
                                Instant.parse("2026-10-05T05:00:00Z"),
                                Instant.parse("2026-10-05T06:00:00Z"),
                                false,
                                "PLAIN")),
                        3));
        int asked = schedules.summaryCalls().size();

        as(OWNER)
                .perform(get("/v1/teams"))
                .andExpect(status().isOk())
                // 두 모임을 같은 시각에 만들어 목록 차례가 정해지지 않는다 — id로 골라 본다.
                .andExpect(jsonPath("$.teams[?(@.id == '%s')].nextSchedule.scheduleId", withSchedule)
                        .value(hasItem(scheduleId.toString())))
                .andExpect(jsonPath("$.teams[?(@.id == '%s')].nextSchedule.title", withSchedule)
                        .value(hasItem("디자인 리뷰")))
                .andExpect(jsonPath("$.teams[?(@.id == '%s')].nextSchedule.startAt", withSchedule)
                        .value(hasItem("2026-10-05T05:00:00Z")))
                .andExpect(jsonPath("$.teams[?(@.id == '%s')].nextSchedule.endAt", withSchedule)
                        .value(hasItem("2026-10-05T06:00:00Z")))
                .andExpect(jsonPath("$.teams[?(@.id == '%s')].nextSchedule.allDay", withSchedule)
                        .value(hasItem(false)))
                .andExpect(jsonPath("$.teams[?(@.id == '%s')].nextSchedule.categoryType", withSchedule)
                        .value(hasItem("PLAIN")))
                .andExpect(jsonPath("$.teams[?(@.id == '%s')].pendingApplicationCount", withSchedule)
                        .value(hasItem(3)))
                .andExpect(
                        jsonPath("$.teams[?(@.id == '%s')].nextSchedule", empty).value(hasItem(nullValue())))
                .andExpect(jsonPath("$.teams[?(@.id == '%s')].pendingApplicationCount", empty)
                        .value(hasItem(0)));
        assertThat(schedules
                        .summaryCalls()
                        .subList(asked, schedules.summaryCalls().size()))
                .as("모임 수와 상관없이 한 번에 묻는다")
                .containsExactly(Set.of(UUID.fromString(withSchedule), UUID.fromString(empty)));
        as(OWNER)
                .perform(get("/v1/teams/{id}", withSchedule))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextSchedule.scheduleId").value(scheduleId.toString()))
                .andExpect(jsonPath("$.pendingApplicationCount").value(3));
    }

    @Test
    void leavesARequestWithTheTypedCodeAndTheOwnerAcceptsItOnce() throws Exception {
        JsonNode created = createTeam(OWNER, "APPROVAL");
        String teamId = created.at("/team/id").asText();

        String requestId = join(
                        FRIEND,
                        "{\"code\": \"" + created.at("/invite/code").asText().toLowerCase() + "\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("REQUESTED"))
                .andReturn()
                .getResponse()
                .getContentAsString()
                .transform(TeamControllerTest::read)
                .get("requestId")
                .asText();
        as(FRIEND)
                .perform(get("/v1/teams"))
                .andExpect(jsonPath("$.teams").isEmpty())
                .andExpect(jsonPath("$.requests[0].requestId").value(requestId))
                .andExpect(jsonPath("$.requests[0].name").value("주말 등산"))
                .andExpect(jsonPath("$.requests[0].ownerName").value("재용"))
                .andExpect(jsonPath("$.requests[0].memberCount").value(1))
                .andExpect(jsonPath("$.requests[0].description").doesNotExist())
                .andExpect(jsonPath("$.requests[0].endsAt").doesNotExist())
                .andExpect(jsonPath("$.requests[0].ownerPhotoUrl").doesNotExist())
                .andExpect(jsonPath("$.limits.used").value(1));
        as(OWNER)
                .perform(get("/v1/teams/{id}/join-requests", teamId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].requestId").value(requestId))
                .andExpect(jsonPath("$[0].name").value("민수"));
        as(FRIEND)
                .perform(get("/v1/teams/{id}/join-requests", teamId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TEAM_NOT_FOUND"));

        as(OWNER)
                .perform(post("/v1/teams/{id}/join-requests/{requestId}/accept", teamId, requestId))
                .andExpect(status().isNoContent());

        as(OWNER)
                .perform(post("/v1/teams/{id}/join-requests/{requestId}/accept", teamId, requestId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TEAM_JOIN_REQUEST_DECIDED"));
        as(FRIEND)
                .perform(get("/v1/teams/{id}", teamId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberCount").value(2))
                .andExpect(jsonPath("$.pendingRequestCount").doesNotExist());
    }

    /** 가입 신청 중인 모임에도 초대 미리보기와 같은 모임 정보 — 소개·모임장(이름·사진)·멤버 수·끝나는 날 — 가 실린다. */
    @Test
    void showsMyPendingRequestWithTheTeamDetailsTheInvitePreviewShows() throws Exception {
        Asset ownerPhoto = assets.save(profilePhoto(OWNER));
        users.save(new User(OWNER, Nickname.of("재용"), ZoneId.of("Asia/Seoul"), ownerPhoto.id()));
        JsonNode created = create(
                        OWNER,
                        """
                        {"name": "주말 러닝 크루", "description": "토요일 아침마다 한강에서 같이 뛰어요",
                         "color": "#FF8A00", "joinPolicy": "APPROVAL",
                         "endsAt": "2026-12-31T14:59:00Z", "endPolicy": "ARCHIVE"}
                        """)
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString()
                .transform(TeamControllerTest::read);
        schedules.openUpcoming(UUID.fromString(created.at("/team/id").asText()), 4);
        join(FRIEND, token(created)).andExpect(status().isOk());
        String pending = createTeam(OWNER, "APPROVAL").at("/invite/code").asText();
        join(FRIEND, "{\"code\": \"" + pending + "\"}").andExpect(status().isOk());

        as(FRIEND)
                .perform(get("/v1/teams"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requests.length()").value(2))
                .andExpect(jsonPath("$.requests[0].name").value("주말 러닝 크루"))
                .andExpect(jsonPath("$.requests[0].description").value("토요일 아침마다 한강에서 같이 뛰어요"))
                .andExpect(jsonPath("$.requests[0].ownerName").value("재용"))
                .andExpect(jsonPath("$.requests[0].ownerPhotoUrl", startsWith("https://")))
                .andExpect(jsonPath("$.requests[0].ownerPhotoUrlExpiresAt").doesNotExist())
                .andExpect(jsonPath("$.requests[0].memberCount").value(1))
                .andExpect(jsonPath("$.requests[0].endsAt").value("2026-12-31T14:59:00Z"))
                .andExpect(jsonPath("$.requests[0].upcomingCount").value(4))
                .andExpect(jsonPath("$.requests[0].createdAt").value("2026-10-04T03:00:00Z"))
                .andExpect(jsonPath("$.requests[1].name").value("주말 등산"))
                .andExpect(jsonPath("$.requests[1].ownerName").value("재용"))
                .andExpect(jsonPath("$.requests[1].description").doesNotExist())
                .andExpect(jsonPath("$.requests[1].endsAt").doesNotExist())
                .andExpect(jsonPath("$.requests[1].upcomingCount").value(0))
                .andExpect(jsonPath("$.requests[0].title").doesNotExist());
        assertThat(schedules.openUpcomingCalls()).as("신청 수와 상관없이 한 번에 센다").hasSize(1);
    }

    /** 초대 미리보기는 앞으로 일정의 수만 싣는다 — 제목·시각은 멤버가 되어야 본다. 일정이 없으면 0이다. */
    @Test
    void previewsTheUpcomingScheduleCountButNoScheduleDetails() throws Exception {
        JsonNode busy = createTeam(OWNER, "APPROVAL");
        JsonNode empty = createTeam(OWNER, "APPROVAL");
        schedules.openUpcoming(UUID.fromString(busy.at("/team/id").asText()), 4);

        resolve(FRIEND, token(busy))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.upcomingCount").value(4))
                .andExpect(jsonPath("$.schedules").doesNotExist())
                .andExpect(jsonPath("$.upcomingSlots").doesNotExist());
        resolve(FRIEND, token(empty))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.upcomingCount").value(0));
    }

    /** 멤버 자리는 모임장의 요금제로 잰다. 다 차면 들어오려는 사람이 409를 받고, 미리보기는 200으로 까닭을 싣는다. */
    @Test
    void refusesTheLastComerOfAFullTeamButStillPreviewsIt() throws Exception {
        limits.put(OWNER, new TeamAllowance(5, 2));
        JsonNode created = createTeam(OWNER, "AUTO");
        join(FRIEND, token(created)).andExpect(status().isOk());

        join(LATE, token(created))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TEAM_FULL"));
        as(LATE).perform(post("/v1/team-invites/resolve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(token(created)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("주말 등산"))
                .andExpect(jsonPath("$.ownerId").value(OWNER.toString()))
                .andExpect(jsonPath("$.ownerName").value("재용"))
                .andExpect(jsonPath("$.memberCount").value(2))
                .andExpect(jsonPath("$.maxMembers").value(2))
                .andExpect(jsonPath("$.myState").value("NONE"))
                .andExpect(jsonPath("$.blockedReason").value("TEAM_FULL"));
    }

    @Test
    void refusesAFifthTeamWithThePlanLimitCode() throws Exception {
        limits.put(FRIEND, new TeamAllowance(1, 10));
        createTeam(FRIEND, "AUTO");
        JsonNode others = createTeam(OWNER, "AUTO");

        create(FRIEND, "{\"name\": \"독서\", \"color\": \"#00AAFF\"}")
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.code").value("TEAM_LIMIT"))
                .andExpect(jsonPath("$.message").value("모임은 1개까지 함께할 수 있어요."));
        join(FRIEND, token(others))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.code").value("TEAM_LIMIT"));
        resolve(FRIEND, token(others)).andExpect(jsonPath("$.blockedReason").value("TEAM_LIMIT"));
    }

    /** 끈 초대는 410이고 미리보기는 까닭을 싣는다. 새 초대를 만들면 옛 토큰은 없는 것(404)이다. */
    @Test
    void answersARevokedInviteWithGoneAndAnOldOneAfterRenewalWithNotFound() throws Exception {
        JsonNode created = createTeam(OWNER, "AUTO");
        String teamId = created.at("/team/id").asText();

        as(OWNER).perform(delete("/v1/teams/{id}/invite", teamId)).andExpect(status().isNoContent());
        resolve(FRIEND, token(created))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.blockedReason").value("INVITE_GONE"));
        join(FRIEND, token(created))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.code").value("TEAM_INVITE_GONE"));
        as(OWNER)
                .perform(get("/v1/teams/{id}/invite", teamId))
                .andExpect(jsonPath("$.live").value(false))
                .andExpect(jsonPath("$.url").doesNotExist());

        as(OWNER)
                .perform(post("/v1/teams/{id}/invite", teamId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.live").value(true));

        join(FRIEND, token(created))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TEAM_INVITE_NOT_FOUND"));
    }

    @Test
    void blocksTypedCodesAfterTenWrongOnesEvenTheRightOne() throws Exception {
        JsonNode created = createTeam(OWNER, "AUTO");

        for (int i = 0; i < 10; i++) {
            resolve(FRIEND, "{\"code\": \"ZZZZZZ\"}")
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("TEAM_INVITE_NOT_FOUND"))
                    .andExpect(jsonPath("$.message").value("코드를 찾지 못했어요. 다시 확인해 주세요."));
        }

        join(FRIEND, "{\"code\": \"" + created.at("/invite/code").asText() + "\"}")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TEAM_INVITE_CODE_ATTEMPTS"));
        join(FRIEND, token(created))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("JOINED"));
    }

    @Test
    void refusesBothOrNeitherOfTokenAndCode() throws Exception {
        join(FRIEND, "{\"token\": \"abc\", \"code\": \"ABCDEF\"}").andExpect(status().isBadRequest());
        join(FRIEND, "{}").andExpect(status().isBadRequest());
    }

    /** 멤버이 모임장의 일을 하면 403, 멤버이 아닌 사람에게는 모임이 없는 것(404)이다. */
    @Test
    void answersAMemberDoingTheOwnersWorkWithForbiddenAndAStrangerWithNotFound() throws Exception {
        JsonNode created = createTeam(OWNER, "AUTO");
        String teamId = created.at("/team/id").asText();
        join(FRIEND, token(created));

        as(FRIEND)
                .perform(get("/v1/teams/{id}/invite", teamId))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TEAM_OWNER_ONLY"));
        as(FRIEND)
                .perform(patch("/v1/teams/{id}", teamId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\": 0, \"name\": \"내 모임\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TEAM_OWNER_ONLY"));
        as(FRIEND)
                .perform(delete("/v1/teams/{id}/members/{userId}", teamId, OWNER))
                .andExpect(status().isForbidden());
        as(STRANGER)
                .perform(get("/v1/teams/{id}", teamId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TEAM_NOT_FOUND"));
        as(STRANGER).perform(get("/v1/teams/{id}/members", teamId)).andExpect(status().isNotFound());
        as(OWNER)
                .perform(delete("/v1/teams/{id}/members/{userId}", teamId, STRANGER))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TEAM_MEMBER_NOT_FOUND"));
    }

    @Test
    void editsOnlyWhatWasSentAndRefusesAStaleVersionAndATooLongName() throws Exception {
        JsonNode created = createTeam(OWNER, "APPROVAL");
        String teamId = created.at("/team/id").asText();

        editTeam(teamId, "{\"version\": 0, \"description\": \"매주 토요일\", \"joinPolicy\": \"AUTO\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("주말 등산"))
                .andExpect(jsonPath("$.description").value("매주 토요일"))
                .andExpect(jsonPath("$.color").value("#FF8A00"))
                .andExpect(jsonPath("$.joinPolicy").value("AUTO"))
                .andExpect(jsonPath("$.version").value(1));

        editTeam(teamId, "{\"version\": 0, \"name\": \"늦은 수정\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TEAM_CHANGED"));
        editTeam(teamId, "{\"version\": 1, \"name\": \"" + "가".repeat(21) + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TEAM_NAME_TOO_LONG"));
        editTeam(teamId, "{\"version\": 1, \"description\": \"\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").doesNotExist());
        editTeam(teamId, "{\"name\": \"버전 없음\"}").andExpect(status().isBadRequest());
    }

    /** 사진은 내가 올린 것만 받고, 멤버은 모임장의 사진을 서버가 만든 만료 주소로 본다. */
    @Test
    void takesOnlyMyOwnPhotoAndShowsItToMembersThroughASignedUrl() throws Exception {
        Asset photo = assets.save(image(OWNER));
        Asset someoneElses = assets.save(image(STRANGER));

        create(
                        OWNER,
                        "{\"name\": \"사진 모임\", \"color\": \"#000000\", \"imageObjectKey\": \""
                                + someoneElses.objectKey() + "\"}")
                .andExpect(status().isNotFound());
        JsonNode created = create(
                        OWNER,
                        "{\"name\": \"사진 모임\", \"color\": \"#000000\", \"joinPolicy\": \"AUTO\", \"imageObjectKey\": \""
                                + photo.objectKey() + "\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.team.imageUrl", startsWith("https://")))
                .andReturn()
                .getResponse()
                .getContentAsString()
                .transform(TeamControllerTest::read);
        join(FRIEND, token(created));

        as(FRIEND)
                .perform(get("/v1/teams/{id}", created.at("/team/id").asText()))
                .andExpect(jsonPath("$.imageUrl")
                        .value(created.at("/team/imageUrl").asText()))
                .andExpect(jsonPath("$.imageUrlExpiresAt").exists());
        editTeam(created.at("/team/id").asText(), "{\"version\": 0, \"clearImage\": true}")
                .andExpect(jsonPath("$.imageUrl").doesNotExist());
    }

    /**
     * 사람 줄마다 프로필 사진이 만료 없는 공개 주소로 실린다 — 멤버·가입 신청·초대 미리보기의 모임장(나가기 후보는 아래 시험). 탈퇴한
     * 사람(유예 중이어도)은 비어 있다.
     */
    @Test
    void showsEachPersonsProfilePhotoAndNoneForTheWithdrawn() throws Exception {
        Asset ownerPhoto = assets.save(profilePhoto(OWNER));
        Asset latePhoto = assets.save(profilePhoto(LATE));
        users.save(new User(OWNER, Nickname.of("재용"), ZoneId.of("Asia/Seoul"), ownerPhoto.id()));
        users.save(new User(LATE, Nickname.of("늦은이"), ZoneId.of("Asia/Seoul"), latePhoto.id()));
        JsonNode created = createTeam(OWNER, "APPROVAL");
        String teamId = created.at("/team/id").asText();
        String code = "{\"code\": \"" + created.at("/invite/code").asText() + "\"}";
        join(LATE, code);

        as(OWNER)
                .perform(get("/v1/teams/{id}/join-requests", teamId))
                .andExpect(jsonPath("$[0].userId").value(LATE.toString()))
                .andExpect(jsonPath("$[0].photoUrl", startsWith("https://")))
                .andExpect(jsonPath("$[0].photoUrlExpiresAt").doesNotExist());
        resolve(STRANGER, code)
                .andExpect(jsonPath("$.ownerName").value("재용"))
                .andExpect(jsonPath("$.ownerPhotoUrl", startsWith("https://")))
                .andExpect(jsonPath("$.ownerPhotoUrlExpiresAt").doesNotExist());
        as(OWNER)
                .perform(get("/v1/teams/{id}/members", teamId))
                .andExpect(jsonPath("$[0].userId").value(OWNER.toString()))
                .andExpect(jsonPath("$[0].photoUrl", startsWith("https://")));

        users.softDeleteById(OWNER, NOW);

        as(OWNER)
                .perform(get("/v1/teams/{id}/members", teamId))
                .andExpect(jsonPath("$[0].userId").value(OWNER.toString()))
                .andExpect(jsonPath("$[0].name").value("재용"))
                .andExpect(jsonPath("$[0].photoUrl").doesNotExist())
                .andExpect(jsonPath("$[0].photoUrlExpiresAt").doesNotExist());
        resolve(STRANGER, code).andExpect(jsonPath("$.ownerPhotoUrl").doesNotExist());
    }

    @Test
    void keepsTheOwnerInWhileMembersRemainAndDeletesTheTeamWhenTheLastOneLeaves() throws Exception {
        JsonNode created = createTeam(OWNER, "AUTO");
        String teamId = created.at("/team/id").asText();
        join(FRIEND, token(created));

        leave(OWNER, teamId)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TEAM_OWNER_CANNOT_LEAVE"));
        leave(FRIEND, teamId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.teamDeleted").value(false));
        leave(OWNER, teamId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.teamDeleted").value(true));
        as(OWNER)
                .perform(get("/v1/teams/{id}", teamId))
                .andExpect(jsonPath("$.status").value("PENDING_DELETE"));
    }

    @Test
    void previewsWhatLeavingDoesToMySchedulesWithCandidateNames() throws Exception {
        users.save(new User(
                OWNER,
                Nickname.of("재용"),
                ZoneId.of("Asia/Seoul"),
                assets.save(profilePhoto(OWNER)).id()));
        JsonNode created = createTeam(OWNER, "AUTO");
        String teamId = created.at("/team/id").asText();
        join(FRIEND, token(created));
        UUID review = UUID.randomUUID();
        UUID lonely = UUID.randomUUID();
        Instant start = Instant.parse("2026-10-05T05:00:00Z");
        schedules.outlook(
                FRIEND,
                new LeaveOutlook(
                        4,
                        List.of(new ScheduleHandover(review, "스프린트 회고", start, List.of(OWNER))),
                        List.of(new UpcomingTeamSchedule(lonely, "1:1 면담", start, FRIEND)),
                        1));

        as(FRIEND)
                .perform(get("/v1/teams/{id}/leave-preview", teamId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.loneOwner").value(false))
                .andExpect(jsonPath("$.schedulesLeavingCalendar").value(4))
                .andExpect(jsonPath("$.needsManager[0].scheduleId").value(review.toString()))
                .andExpect(jsonPath("$.needsManager[0].title").value("스프린트 회고"))
                .andExpect(jsonPath("$.needsManager[0].candidates[0].userId").value(OWNER.toString()))
                .andExpect(jsonPath("$.needsManager[0].candidates[0].name").value("재용"))
                .andExpect(jsonPath("$.needsManager[0].candidates[0].photoUrl", startsWith("https://")))
                .andExpect(jsonPath("$.deletedOnLeave[0].scheduleId").value(lonely.toString()))
                .andExpect(jsonPath("$.autoHandedOver").value(1));
        as(OWNER)
                .perform(get("/v1/teams/{id}/leave-preview", teamId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TEAM_OWNER_CANNOT_LEAVE"));
        as(STRANGER).perform(get("/v1/teams/{id}/leave-preview", teamId)).andExpect(status().isNotFound());

        leave(FRIEND, teamId).andExpect(status().isOk());

        as(OWNER)
                .perform(get("/v1/teams/{id}/leave-preview", teamId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.loneOwner").value(true))
                .andExpect(jsonPath("$.schedulesLeavingCalendar").value(0));
    }

    @Test
    void handsTheTeamOverToAMember() throws Exception {
        JsonNode created = createTeam(OWNER, "AUTO");
        String teamId = created.at("/team/id").asText();
        join(FRIEND, token(created));

        as(OWNER)
                .perform(put("/v1/teams/{id}/owner", teamId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\": \"" + FRIEND + "\"}"))
                .andExpect(status().isNoContent());

        as(FRIEND).perform(get("/v1/teams/{id}/invite", teamId)).andExpect(status().isOk());
        leave(OWNER, teamId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.teamDeleted").value(false));
    }

    /** 삭제는 삭제 대기다 — 모임장에게만 보이고 purgeAt까지 되살릴 수 있다. */
    @Test
    void deletesIntoAWaitingStateOnlyTheOwnerSeesAndRestoresItOnce() throws Exception {
        JsonNode created = createTeam(OWNER, "AUTO");
        String teamId = created.at("/team/id").asText();
        join(FRIEND, token(created));

        as(OWNER)
                .perform(delete("/v1/teams/{id}", teamId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_DELETE"))
                .andExpect(jsonPath("$.purgeAt").value("2026-10-11T03:00:00Z"));

        as(FRIEND).perform(get("/v1/teams/{id}", teamId)).andExpect(status().isNotFound());
        as(FRIEND).perform(get("/v1/teams")).andExpect(jsonPath("$.teams").isEmpty());
        as(OWNER)
                .perform(get("/v1/teams"))
                .andExpect(jsonPath("$.teams[0].purgeAt").value("2026-10-11T03:00:00Z"))
                .andExpect(jsonPath("$.limits.used").value(0));
        as(OWNER)
                .perform(post("/v1/teams/{id}/restore", teamId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.team.status").value("ACTIVE"))
                .andExpect(jsonPath("$.team.purgeAt").doesNotExist())
                .andExpect(jsonPath("$.team.memberCount").value(2))
                .andExpect(jsonPath("$.excludedMembers").isEmpty());
        as(OWNER)
                .perform(post("/v1/teams/{id}/restore", teamId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TEAM_NOT_RESTORABLE"));
    }

    private JsonNode createTeam(UUID owner, String joinPolicy) throws Exception {
        return create(owner, "{\"name\": \"주말 등산\", \"color\": \"#FF8A00\", \"joinPolicy\": \"" + joinPolicy + "\"}")
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString()
                .transform(TeamControllerTest::read);
    }

    private ResultActions create(UUID user, String json) throws Exception {
        return as(user).perform(post("/v1/teams")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private ResultActions editTeam(String teamId, String json) throws Exception {
        return as(OWNER)
                .perform(patch("/v1/teams/{id}", teamId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json));
    }

    private ResultActions join(UUID user, String json) throws Exception {
        return as(user).perform(post("/v1/team-invites/join")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private ResultActions resolve(UUID user, String json) throws Exception {
        return as(user).perform(post("/v1/team-invites/resolve")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private ResultActions leave(UUID user, String teamId) throws Exception {
        return as(user).perform(post("/v1/teams/{id}/leave", teamId));
    }

    private static String token(JsonNode created) {
        String url = created.at("/invite/url").asText();
        return "{\"token\": \"" + url.substring(url.lastIndexOf('/') + 1) + "\"}";
    }

    private static Asset profilePhoto(UUID ownerId) {
        UUID id = UUID.randomUUID();
        return Asset.pending(
                        id,
                        ownerId,
                        AssetType.PROFILE_PHOTO,
                        "public/" + ownerId + "/" + id + ".jpg",
                        "image/jpeg",
                        2048)
                .markUploaded();
    }

    private static Asset image(UUID ownerId) {
        UUID id = UUID.randomUUID();
        return Asset.pending(id, ownerId, AssetType.IMAGE, ownerId + "/" + id + ".jpg", "image/jpeg", 2048)
                .markUploaded();
    }

    private static JsonNode read(String body) {
        try {
            return JSON.readTree(body);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private MockMvc as(UUID user) {
        return MockMvcBuilders.standaloneSetup(teamController, inviteController, joinRequestController)
                .setCustomArgumentResolvers(new FixedAccessToken(user, NOW))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(new ObjectMapper()
                        .findAndRegisterModules()
                        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }
}
