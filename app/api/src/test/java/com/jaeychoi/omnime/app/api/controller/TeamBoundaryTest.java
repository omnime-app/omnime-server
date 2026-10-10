package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Locale;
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
import com.jaeychoi.omnime.domain.team.schedule.TeamSchedules;
import com.jaeychoi.omnime.domain.team.view.GetTeam;
import com.jaeychoi.omnime.domain.team.view.ListMyTeams;

/**
 * 모임 API의 경계값 — 이름 20/21자, 설명 100/101자, 색 {@code #RRGGBB}, 초대 열쇠의 토큰·코드 둘 중 하나, 토큰 128/129자, 코드
 * 32/33자.
 *
 * <p>이름·설명·색의 규칙은 모두 도메인이 보고 칸마다 코드를 싣는다. API 명세(TeamApiSpec)가 400을 {@code TEAM_NAME_BLANK}·
 * {@code TEAM_NAME_TOO_LONG}·{@code TEAM_DESCRIPTION_TOO_LONG}·{@code TEAM_COLOR_INVALID}로 약속하므로, 요청 본문 검증이 먼저 막아
 * 코드가 빠지면 앱은 칸마다 다른 문구를 보일 수 없다. 본문 상한(이름 1000·설명 5000·색 64)은 남용만 막는다. 만들기와 고치기는 같은
 * 칸에 같은 답을 한다.
 */
class TeamBoundaryTest {

    private static final Instant NOW = Instant.parse("2026-10-04T03:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID FRIEND = UUID.randomUUID();
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String GRINNING = "😀";

    private final InMemoryTeams teams = new InMemoryTeams();
    private final TeamAllowances allowances = userId -> new TeamAllowance(5, 10);
    private final InMemoryInviteCodeAttempts codeAttempts = new InMemoryInviteCodeAttempts(10);
    private final InMemoryAssetRepository assets = new InMemoryAssetRepository();
    private final InMemoryScheduleMembers people = new InMemoryScheduleMembers(new InMemoryScheduleRepository());
    private final TeamLookups lookups = new TeamLookups(
            assets,
            new GetAssetReadUrl(assets, new StubAssetStorage(), new InMemoryAssetReadUrlCache()),
            people,
            new TeamProperties(new TeamProperties.Invite("https://omnime.p-e.kr/t/", "unused"), null, null, null),
            NoPeoplePhotos.create());
    private final GetTeam getTeam = new GetTeam(teams, allowances, TeamSchedules.NONE);
    private final GetTeamInvite getTeamInvite = new GetTeamInvite(teams, allowances, CLOCK);
    private final TeamController teamController = new TeamController(
            new CreateTeam(teams, allowances, TeamFixtures.DIGEST, CLOCK),
            new ListMyTeams(teams, allowances, TeamSchedules.NONE),
            getTeam,
            new EditTeam(teams, allowances, TeamSchedules.NONE, TeamEvents.NONE, CLOCK),
            new DeleteTeam(teams, TeamSchedules.NONE, TeamEvents.NONE, CLOCK),
            new RestoreTeam(teams, allowances, TeamSchedules.NONE, TeamEvents.NONE, TeamIntegrations.NONE, CLOCK),
            new LeaveTeam(teams, TeamSchedules.NONE, TeamEvents.NONE, CLOCK),
            new PreviewLeaveTeam(teams, TeamSchedules.NONE),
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
            new ResolveTeamInvite(teams, allowances, TeamFixtures.DIGEST, codeAttempts, TeamSchedules.NONE, CLOCK),
            new JoinTeam(teams, allowances, TeamFixtures.DIGEST, codeAttempts, TeamEvents.NONE, CLOCK),
            lookups);
    private final TeamJoinRequestController joinRequestController = new TeamJoinRequestController(
            new ListJoinRequests(teams),
            new AcceptJoinRequest(teams, allowances, TeamEvents.NONE, CLOCK),
            new DeclineJoinRequest(teams, TeamEvents.NONE, CLOCK),
            new CancelJoinRequest(teams, CLOCK),
            lookups);

    // ---- 이름·설명·색 ----

    @Test
    void createsWithATwentyCharacterNameAndRefusesTwentyOneWithItsCode() throws Exception {
        create(teamJson("가".repeat(20), null, "#FF8A00"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.team.name").value("가".repeat(20)));
        create(teamJson("가".repeat(21), null, "#FF8A00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TEAM_NAME_TOO_LONG"));
    }

    /** 명세대로 그림 문자 하나를 한 글자로 센다 — 20개(UTF-16 40칸)는 201, 21개는 400. */
    @Test
    void countsEmojiAsOneCharacterAtTheTwentyCharacterEdge() throws Exception {
        create(teamJson(GRINNING.repeat(20), null, "#FF8A00")).andExpect(status().isCreated());
        create(teamJson(GRINNING.repeat(21), null, "#FF8A00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TEAM_NAME_TOO_LONG"));
    }

    @Test
    void createsWithAHundredCharacterDescriptionAndRefusesAHundredAndOneWithItsCode() throws Exception {
        create(teamJson("주말 등산", "나".repeat(100), "#FF8A00"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.team.description").value("나".repeat(100)));
        create(teamJson("주말 등산", "나".repeat(101), "#FF8A00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TEAM_DESCRIPTION_TOO_LONG"));
    }

    /** 고치기의 이름도 같은 자리에서 갈린다. */
    @Test
    void editsToATwentyCharacterNameAndRefusesTwentyOne() throws Exception {
        String teamId = createdTeamId();

        edit(teamId, "{\"version\": 0, \"name\": \"" + "다".repeat(20) + "\"}").andExpect(status().isOk());
        edit(teamId, "{\"version\": 1, \"name\": \"" + "다".repeat(21) + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TEAM_NAME_TOO_LONG"));
    }

    /** 고치기에서 공백만 있는 이름은 도메인까지 가서 {@code TEAM_NAME_BLANK}를 받는다. */
    @Test
    void refusesAWhitespaceOnlyNameOnEditWithTheBlankNameCode() throws Exception {
        String teamId = createdTeamId();

        edit(teamId, "{\"version\": 0, \"name\": \"   \"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TEAM_NAME_BLANK"));
    }

    /** 만들기에서도 공백만 있는 이름은 명세대로 {@code TEAM_NAME_BLANK}다 — 고치기와 같은 답이다. */
    @Test
    void refusesAWhitespaceOnlyNameOnCreateWithTheBlankNameCode() throws Exception {
        create(teamJson("   ", null, "#FF8A00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TEAM_NAME_BLANK"));
        create(teamJson("", null, "#FF8A00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TEAM_NAME_BLANK"));
    }

    /** 전각 공백만 있는 이름도 빈 이름이다. */
    @Test
    void refusesAnIdeographicSpaceNameWithTheBlankNameCode() throws Exception {
        create(teamJson("　", null, "#FF8A00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TEAM_NAME_BLANK"));
    }

    /** 소문자 색은 대문자로 저장한다 — 일정 분류의 색과 같다. */
    @Test
    void createsWithALowercaseHexColorAndStoresItUppercase() throws Exception {
        create(teamJson("주말 등산", null, "#ff8a0b"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.team.color").value("#FF8A0B"));
    }

    /** 색을 빼면 빈 색이다 — 코드 없는 400이 아니라 {@code TEAM_COLOR_INVALID}. */
    @Test
    void refusesAMissingColorWithTheColorCode() throws Exception {
        create("{\"name\": \"주말 등산\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TEAM_COLOR_INVALID"));
    }

    /** 만들기와 고치기는 같은 칸에 같은 코드로 답한다. */
    @Test
    void answersCreateAndEditWithTheSameCodeForTheSameField() throws Exception {
        String teamId = createdTeamId();
        String[][] cases = {
            {"name", "   ", "TEAM_NAME_BLANK"},
            {"name", "\u200B\u00A0", "TEAM_NAME_BLANK"},
            {"name", "가".repeat(21), "TEAM_NAME_TOO_LONG"},
            {"description", "나".repeat(101), "TEAM_DESCRIPTION_TOO_LONG"},
            {"color", "빨강", "TEAM_COLOR_INVALID"},
            {"color", "#FFF", "TEAM_COLOR_INVALID"},
        };

        for (String[] c : cases) {
            var createBody = JSON.createObjectNode().put("name", "주말 등산").put("color", "#FF8A00");
            createBody.put(c[0], c[1]);
            var editBody = JSON.createObjectNode().put("version", 0);
            editBody.put(c[0], c[1]);

            create(JSON.writeValueAsString(createBody))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(c[2]));
            edit(teamId, JSON.writeValueAsString(editBody))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(c[2]));
        }
    }

    /** 17자 색과 빈 색은 명세대로 {@code TEAM_COLOR_INVALID}다. */
    @Test
    void refusesASeventeenCharacterOrBlankColorWithTheColorCode() throws Exception {
        create(teamJson("주말 등산", null, "a".repeat(17)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TEAM_COLOR_INVALID"));
        create(teamJson("주말 등산", null, " "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TEAM_COLOR_INVALID"));
    }

    /** 예전 본문 상한(이름 200·설명 1000)을 넘는 글도 너무 긴 이름·설명이다 — 칸의 코드로 답한다. */
    @Test
    void refusesANameOrDescriptionPastTheBodyCapWithTheFieldCode() throws Exception {
        create(teamJson("가".repeat(201), null, "#FF8A00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TEAM_NAME_TOO_LONG"));
        create(teamJson("주말 등산", "나".repeat(1001), "#FF8A00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TEAM_DESCRIPTION_TOO_LONG"));
    }

    // ---- 초대 열쇠 ----

    @Test
    void refusesBothOrNeitherOfTokenAndCodeIncludingBlankOnes() throws Exception {
        join("{\"token\": \"abc\", \"code\": \"ABCDEF\"}").andExpect(status().isBadRequest());
        join("{}").andExpect(status().isBadRequest());
        join("{\"token\": \"  \"}").andExpect(status().isBadRequest());
        join("{\"token\": \"\", \"code\": \" \"}").andExpect(status().isBadRequest());
    }

    /** 빈 토큰은 없는 것으로 본다(고정) — 빈 토큰과 코드를 함께 보내면 코드로 들어간다. */
    @Test
    void treatsABlankTokenAsAbsentAndUsesTheCodeBesideIt() throws Exception {
        JsonNode created = createTeam();

        join("{\"token\": \" \", \"code\": \"" + created.at("/invite/code").asText() + "\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("JOINED"));
    }

    /** 소문자·앞뒤 공백 코드는 같은 코드다(명세: 앞뒤 공백과 대소문자는 가리지 않는다). */
    @Test
    void acceptsALowercaseCodeWithSurroundingSpaces() throws Exception {
        JsonNode created = createTeam();
        String code = created.at("/invite/code").asText().toLowerCase(Locale.ROOT);

        join("{\"code\": \"  " + code + " \"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("JOINED"));
    }

    /** 가운데 공백이 낀 코드는 없는 코드다(고정) — 404이고 틀린 시도 하나로 센다. */
    @Test
    void treatsACodeWithAnInnerSpaceAsNotFound() throws Exception {
        JsonNode created = createTeam();
        String code = created.at("/invite/code").asText();

        join("{\"code\": \"" + code.substring(0, 3) + " " + code.substring(3) + "\"}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TEAM_INVITE_NOT_FOUND"));
    }

    /** 토큰은 128자까지 받는다 — 128자는 찾아보고 404, 129자는 찾기 전에 400. */
    @Test
    void looksUpATokenOfOneHundredTwentyEightCharactersButRefusesOneHundredTwentyNine() throws Exception {
        join("{\"token\": \"" + "a".repeat(128) + "\"}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TEAM_INVITE_NOT_FOUND"));
        join("{\"token\": \"" + "a".repeat(129) + "\"}").andExpect(status().isBadRequest());
    }

    /** 코드 칸은 32자까지 받는다(앞뒤 공백을 붙여 보내는 앱을 위해) — 32자는 찾아보고 404, 33자는 400이고 세지 않는다. */
    @Test
    void looksUpACodeFieldOfThirtyTwoCharactersButRefusesThirtyThree() throws Exception {
        join("{\"code\": \"" + "A".repeat(32) + "\"}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TEAM_INVITE_NOT_FOUND"));
        join("{\"code\": \"" + "A".repeat(33) + "\"}").andExpect(status().isBadRequest());
        assertThat(codeAttempts.failuresOf(FRIEND))
                .as("본문 검증에서 막힌 것은 틀린 시도로 세지 않는다")
                .isEqualTo(1);
    }

    // ---- 도우미 ----

    private String createdTeamId() throws Exception {
        return createTeam().at("/team/id").asText();
    }

    private JsonNode createTeam() throws Exception {
        String body = create(teamJson("주말 등산", null, "#FF8A00"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JSON.readTree(body);
    }

    private static String teamJson(String name, String description, String color) throws Exception {
        var node = JSON.createObjectNode().put("name", name).put("color", color).put("joinPolicy", "AUTO");
        if (description != null) {
            node.put("description", description);
        }
        return JSON.writeValueAsString(node);
    }

    private ResultActions create(String json) throws Exception {
        return as(OWNER)
                .perform(post("/v1/teams")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json));
    }

    private ResultActions edit(String teamId, String json) throws Exception {
        return as(OWNER)
                .perform(patch("/v1/teams/{id}", teamId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json));
    }

    private ResultActions join(String json) throws Exception {
        return as(FRIEND)
                .perform(post("/v1/team-invites/join")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json));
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
