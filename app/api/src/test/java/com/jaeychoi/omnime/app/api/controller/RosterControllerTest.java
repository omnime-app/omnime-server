package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.jaeychoi.omnime.app.api.config.TeamProperties;
import com.jaeychoi.omnime.domain.asset.GetAssetReadUrl;
import com.jaeychoi.omnime.domain.asset.InMemoryAssetReadUrlCache;
import com.jaeychoi.omnime.domain.asset.InMemoryAssetRepository;
import com.jaeychoi.omnime.domain.asset.StubAssetStorage;
import com.jaeychoi.omnime.domain.moderation.block.InMemoryUserBlocks;
import com.jaeychoi.omnime.domain.moderation.block.UserBlock;
import com.jaeychoi.omnime.domain.roster.InMemoryRosterTemplates;
import com.jaeychoi.omnime.domain.roster.InMemoryRosters;
import com.jaeychoi.omnime.domain.roster.RosterLimits;
import com.jaeychoi.omnime.domain.roster.RosterTeam;
import com.jaeychoi.omnime.domain.roster.RosterTeams;
import com.jaeychoi.omnime.domain.roster.ask.AskRosterMember;
import com.jaeychoi.omnime.domain.roster.ask.InMemoryRosterAsks;
import com.jaeychoi.omnime.domain.roster.manage.AssignRosterShifts;
import com.jaeychoi.omnime.domain.roster.manage.CheckRoster;
import com.jaeychoi.omnime.domain.roster.manage.ConvertRosterGuest;
import com.jaeychoi.omnime.domain.roster.manage.CreateRoster;
import com.jaeychoi.omnime.domain.roster.manage.DeleteRoster;
import com.jaeychoi.omnime.domain.roster.manage.EditRosterCells;
import com.jaeychoi.omnime.domain.roster.manage.EditRosterMembers;
import com.jaeychoi.omnime.domain.roster.manage.RosterGate;
import com.jaeychoi.omnime.domain.roster.manage.SetRosterDayDemand;
import com.jaeychoi.omnime.domain.roster.manage.StartRosterEditing;
import com.jaeychoi.omnime.domain.roster.manage.UpdateRoster;
import com.jaeychoi.omnime.domain.roster.manage.ViewRosters;
import com.jaeychoi.omnime.domain.roster.publish.InMemoryRosterCalendar;
import com.jaeychoi.omnime.domain.roster.publish.PublishRoster;
import com.jaeychoi.omnime.domain.roster.publish.RosterAnnouncement;
import com.jaeychoi.omnime.domain.roster.publish.RosterNotice;
import com.jaeychoi.omnime.domain.roster.request.InMemoryRosterRequests;
import com.jaeychoi.omnime.domain.roster.request.RosterRequestEvents;
import com.jaeychoi.omnime.domain.roster.request.RosterRequestWindow;
import com.jaeychoi.omnime.domain.roster.request.SubmitRosterRequest;
import com.jaeychoi.omnime.domain.roster.request.ViewRosterRequests;
import com.jaeychoi.omnime.domain.roster.solve.ChooseRosterCandidate;
import com.jaeychoi.omnime.domain.roster.solve.GreedyRosterSolver;
import com.jaeychoi.omnime.domain.roster.solve.InMemoryRosterSolveRuns;
import com.jaeychoi.omnime.domain.roster.solve.QueueRosterSolve;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolveQueue;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolveSettings;
import com.jaeychoi.omnime.domain.roster.solve.RunRosterSolve;
import com.jaeychoi.omnime.domain.roster.solve.StartRosterSolve;
import com.jaeychoi.omnime.domain.roster.solve.ViewRosterSolve;
import com.jaeychoi.omnime.domain.roster.swap.CloseStaleRosterSwaps;
import com.jaeychoi.omnime.domain.roster.swap.InMemoryRosterSwaps;
import com.jaeychoi.omnime.domain.roster.swap.RosterBlocks;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwapEvents;
import com.jaeychoi.omnime.domain.roster.swap.ViewRosterSwaps;
import com.jaeychoi.omnime.domain.roster.template.DeleteRosterTemplate;
import com.jaeychoi.omnime.domain.roster.template.ListRosterTemplates;
import com.jaeychoi.omnime.domain.roster.template.SaveRosterTemplate;
import com.jaeychoi.omnime.domain.roster.view.ListRosterCards;
import com.jaeychoi.omnime.domain.roster.view.ViewPublishedRoster;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.team.TeamNotFoundException;
import com.jaeychoi.omnime.domain.team.TeamOwnerOnlyException;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;

/**
 * 근무 규칙·근무표의 HTTP 계약 — 규칙 덩어리의 모양과 기본값, 모르는 조건의 400, 근무할 멤버 상한의 문구, 직접 배정 뒤의 경고,
 * 칸 후보와 사전 점검의 모양. 앱이 이 본문을 그대로 디코딩한다.
 */
class RosterControllerTest {

    private static final Instant NOW = Instant.parse("2026-11-20T03:00:00Z");
    private static final UUID TEAM = UUID.randomUUID();
    private static final UUID OWNER = UUID.randomUUID();
    private static final String TODAY = "2026-11-20";
    private static final List<UUID> PEOPLE =
            Stream.generate(UUID::randomUUID).limit(21).toList();

    private final InMemoryRosters rosters = new InMemoryRosters();
    private final InMemoryRosterTemplates templates = new InMemoryRosterTemplates();
    private final RosterTeams teams = new RosterTeams() {
        @Override
        public RosterTeam requireOwner(UUID userId, UUID teamId) {
            if (!userId.equals(OWNER)) {
                throw new TeamOwnerOnlyException(teamId);
            }
            return team(teamId);
        }

        @Override
        public RosterTeam requireMember(UUID userId, UUID teamId) {
            if (!userId.equals(OWNER) && !PEOPLE.contains(userId)) {
                throw new TeamNotFoundException(teamId);
            }
            return team(teamId);
        }

        private RosterTeam team(UUID teamId) {
            Set<UUID> members = new HashSet<>(PEOPLE);
            members.add(OWNER);
            return new RosterTeam(teamId, OWNER, members);
        }

        @Override
        public RosterTeam requireActiveOwner(UUID userId, UUID teamId) {
            return requireOwner(userId, teamId);
        }

        @Override
        public RosterTeam requireActiveMember(UUID userId, UUID teamId) {
            return requireMember(userId, teamId);
        }

        @Override
        public boolean active(UUID teamId) {
            return true;
        }

        @Override
        public Optional<UUID> ownerOf(UUID teamId) {
            return Optional.of(OWNER);
        }
    };
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final RosterLimits limits = new RosterLimits(20, 1240, 62);
    private final RosterGate gate = new RosterGate(rosters, teams);
    private final InMemoryRosterRequests requests = new InMemoryRosterRequests();
    private final InMemoryRosterAsks asks = new InMemoryRosterAsks();
    private final CheckRoster check = new CheckRoster(rosters, gate, (from, to) -> Set.of(), requests);
    private final InMemoryRosterSolveRuns solveRuns = new InMemoryRosterSolveRuns();
    private final List<UUID> queued = new ArrayList<>();
    private final RosterSolveQueue solveQueue = new RosterSolveQueue() {
        @Override
        public void enqueue(UUID runId) {
            queued.add(runId);
        }

        @Override
        public Optional<UUID> poll(java.time.Duration timeout) {
            return Optional.empty();
        }
    };
    private final List<String> solveNotices = new ArrayList<>();
    private final RosterSolveSettings solveSettings = RosterSolveSettings.defaults();
    private final GreedyRosterSolver solver = new GreedyRosterSolver();
    private final QueueRosterSolve queueSolve = new QueueRosterSolve(
            solveRuns,
            solveQueue,
            (roster, run, count) -> solveNotices.add(run.outcome() + ":" + count),
            check,
            Runnable::run,
            solveSettings);
    private final RunRosterSolve runSolve = new RunRosterSolve(
            rosters,
            solveRuns,
            solver,
            check,
            (roster, run, count) -> solveNotices.add(run.outcome() + ":" + count),
            solveSettings,
            clock);
    private final RosterTemplateController templateController = new RosterTemplateController(
            new ListRosterTemplates(templates, teams),
            new SaveRosterTemplate(templates, teams, clock),
            new DeleteRosterTemplate(templates, teams, clock));
    private final InMemoryRosterCalendar calendar = new InMemoryRosterCalendar();
    private final List<RosterAnnouncement> announced = new ArrayList<>();
    private final InMemoryAssetRepository assets = new InMemoryAssetRepository();
    private final GetAssetReadUrl readUrls =
            new GetAssetReadUrl(assets, new StubAssetStorage(), new InMemoryAssetReadUrlCache());
    private final InMemoryScheduleMembers names = new InMemoryScheduleMembers(new InMemoryScheduleRepository());
    private final TeamLookups lookups = new TeamLookups(
            assets,
            readUrls,
            names,
            new TeamProperties(new TeamProperties.Invite("https://omnime.p-e.kr/t/", "unused"), null, null, null),
            new PeoplePhotos(new InMemoryUsers(), readUrls));
    private final InMemoryUserBlocks blocks = new InMemoryUserBlocks();
    private final InMemoryRosterSwaps swaps = new InMemoryRosterSwaps(rosters);
    private final EditRosterMembers members = new EditRosterMembers(
            rosters,
            gate,
            templates,
            limits,
            calendar,
            announced::add,
            new CloseStaleRosterSwaps(swaps, RosterSwapEvents.NONE),
            clock);
    private final List<String> requestNotices = new ArrayList<>();
    private final RosterRequestEvents requestEvents = new RosterRequestEvents() {
        @Override
        public void opened(com.jaeychoi.omnime.domain.roster.Roster roster, java.util.Collection<UUID> recipients) {
            recipients.forEach(user -> requestNotices.add("opened:" + user));
        }

        @Override
        public void due(com.jaeychoi.omnime.domain.roster.Roster roster, java.util.Collection<UUID> recipients) {}

        @Override
        public void reminded(
                com.jaeychoi.omnime.domain.roster.Roster roster,
                java.time.LocalDate day,
                java.util.Collection<UUID> recipients) {
            recipients.forEach(user -> requestNotices.add("reminded:" + user));
        }

        @Override
        public void deadlineChanged(
                com.jaeychoi.omnime.domain.roster.Roster roster, java.util.Collection<UUID> recipients) {
            recipients.forEach(user -> requestNotices.add("deadline:" + user));
        }

        @Override
        public void asked(
                com.jaeychoi.omnime.domain.roster.Roster roster, com.jaeychoi.omnime.domain.roster.ask.RosterAsk ask) {
            requestNotices.add("asked:" + ask.userId());
        }

        @Override
        public void answered(
                com.jaeychoi.omnime.domain.roster.Roster roster, com.jaeychoi.omnime.domain.roster.ask.RosterAsk ask) {
            requestNotices.add(ask.status() + ":" + ask.userId());
        }
    };
    private final RosterController rosterController = new RosterController(
            new CreateRoster(rosters, templates, teams, limits, owner -> 500, clock),
            new ViewRosters(rosters, teams, gate),
            members,
            new SetRosterDayDemand(rosters, gate, limits, clock),
            new StartRosterEditing(rosters, gate, check, clock),
            new AssignRosterShifts(rosters, gate, check, limits, clock),
            check,
            new DeleteRoster(rosters, gate, calendar, new CloseStaleRosterSwaps(swaps, RosterSwapEvents.NONE), clock),
            new PublishRoster(rosters, gate, check, calendar, announced::add, clock),
            new ViewPublishedRoster(gate, check, clock),
            new ListRosterCards(
                    rosters,
                    teams,
                    check,
                    requests,
                    solveRuns,
                    swaps,
                    clock,
                    new ViewRosterSwaps(rosters, gate, teams, check, swaps, RosterBlocks.NONE)),
            lookups,
            TestLenses.over(blocks),
            new UpdateRoster(rosters, gate, owner -> 500, requestEvents, clock),
            new ViewRosterSwaps(rosters, gate, teams, check, swaps, RosterBlocks.NONE),
            new EditRosterCells(
                    rosters,
                    gate,
                    check,
                    new PublishRoster(rosters, gate, check, calendar, announced::add, clock),
                    limits,
                    clock),
            new ConvertRosterGuest(rosters, gate, templates, check, solveRuns, calendar, announced::add, clock));
    private final RosterRequestController requestController = new RosterRequestController(
            new RosterRequestWindow(rosters, gate, teams, check, requests, requestEvents, queueSolve, clock),
            new SubmitRosterRequest(rosters, teams, requests, clock),
            new ViewRosterRequests(rosters, gate, requests, clock),
            new AskRosterMember(rosters, gate, teams, asks, requests, requestEvents, queueSolve, clock),
            new ViewRosters(rosters, teams, gate),
            TeamDirectory.NONE,
            lookups,
            TestLenses.over(blocks));
    private final RosterSolveController solveController = new RosterSolveController(
            new StartRosterSolve(rosters, gate, check, solveRuns, queueSolve, solveSettings, clock),
            new ViewRosterSolve(rosters, gate, solveRuns, check),
            new ChooseRosterCandidate(rosters, gate, solveRuns, check, clock),
            lookups,
            TestLenses.over(blocks));
    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();

    @Test
    void createsATemplateWithDefaultConditionsAndAnAutoNightShift() throws Exception {
        as(OWNER)
                .perform(post("/v1/teams/" + TEAM + "/roster-templates")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(templateBody(null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("카페 기본"))
                .andExpect(jsonPath("$.rules.version").value(1))
                .andExpect(jsonPath("$.rules.holidayMode").value("WEEKEND"))
                .andExpect(jsonPath("$.rules.shifts[0].start").value("07:00:00"))
                .andExpect(jsonPath("$.rules.shifts[0].night").value(false))
                .andExpect(jsonPath("$.rules.shifts[1].night").value(true))
                .andExpect(jsonPath("$.rules.conditions.length()").value(16))
                .andExpect(jsonPath("$.rules.conditions[?(@.type == 'WEEKLY_MAX_DAYS')].value")
                        .value(5));

        as(OWNER)
                .perform(get("/v1/teams/" + TEAM + "/roster-templates"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].positionCount").value(1))
                .andExpect(jsonPath("$[0].shiftCount").value(2))
                .andExpect(jsonPath("$[0].weekdayDailyTotal").value(2))
                .andExpect(jsonPath("$[0].weekendDailyTotal").value(3))
                .andExpect(jsonPath("$[0].conditionCount").value(16));
    }

    @Test
    void refusesAnUnknownConditionWithItsOwnCode() throws Exception {
        as(OWNER)
                .perform(post("/v1/teams/" + TEAM + "/roster-templates")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(templateBody("[{\"type\": \"NO_MONDAYS\", \"value\": 1, \"hard\": true}]")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ROSTER_RULES_UNKNOWN_CONDITION"));
    }

    @Test
    void onlyTheOwnerManagesTemplates() throws Exception {
        as(PEOPLE.get(0))
                .perform(post("/v1/teams/" + TEAM + "/roster-templates")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(templateBody(null)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TEAM_OWNER_ONLY"));
    }

    @Test
    void refusesTheTwentyFirstMemberWithTheScreenCopy() throws Exception {
        String templateId = createTemplate();

        as(OWNER)
                .perform(post("/v1/teams/" + TEAM + "/rosters")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rosterBody(templateId, PEOPLE)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ROSTER_MEMBER_LIMIT"))
                .andExpect(jsonPath("$.message").value("근무표마다 최대 20명까지 추가할 수 있어요."))
                .andExpect(jsonPath("$.details[0].limit").value(20));
    }

    /** 임시 멤버(임시 멤버 서버 2) — 응답의 userId는 근무 멤버 번호, guest: true, 이름은 근무표의 이름. 칸·짝도 같은 번호로 싣는다. */
    @Test
    void createsGuestsAndShowsThemWithMemberIdsAndTheGuestFlag() throws Exception {
        String templateId = createTemplate();
        UUID minji = PEOPLE.get(0);
        String created = as(OWNER)
                .perform(post("/v1/teams/" + TEAM + "/rosters")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"title": "12월 근무표", "startDate": "2026-12-01", "endDate": "2026-12-31", "mode": "DIRECT",
                                 "templateId": "%s", "members": [{"userId": "%s", "positionIds": ["barista"]}],
                                 "guests": [{"name": " 유진 ", "positionIds": ["barista"], "weeklyMaxDays": 3}],
                                 "guestPairs": [{"kind": "TOGETHER", "first": {"guestName": "유진"},
                                                 "second": {"userId": "%s"}}]}
                                """
                                        .formatted(templateId, minji, minji)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.members.length()").value(2))
                .andExpect(jsonPath("$.members[?(@.guest == true)].name").value("유진"))
                .andExpect(jsonPath("$.members[?(@.guest == false)].userId").value(minji.toString()))
                .andExpect(jsonPath("$.rules.pairs[0].firstGuest").value(true))
                .andExpect(jsonPath("$.rules.pairs[0].secondGuest").value(false))
                .andExpect(jsonPath("$.rules.pairs[0].second").value(minji.toString()))
                .andReturn()
                .getResponse()
                .getContentAsString();
        com.fasterxml.jackson.databind.JsonNode roster = json.readTree(created);
        String rosterId = roster.get("id").asText();
        com.fasterxml.jackson.databind.JsonNode guest = null;
        for (com.fasterxml.jackson.databind.JsonNode member : roster.get("members")) {
            if (member.get("guest").asBoolean()) {
                guest = member;
            }
        }
        String guestId = guest.get("memberId").asText();
        assertThat(guest.get("userId").asText()).isEqualTo(guestId);
        assertThat(roster.get("rules").get("pairs").get(0).get("first").asText())
                .isEqualTo(guestId);
        for (UUID more : PEOPLE.subList(1, 4)) {
            as(OWNER)
                    .perform(put("/v1/rosters/" + rosterId + "/members/" + more)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"positionIds\": [\"barista\"]}"))
                    .andExpect(status().isOk());
        }

        as(OWNER)
                .perform(post("/v1/rosters/" + rosterId + "/guests")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"유진\", \"positionIds\": [\"barista\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ROSTER_DUPLICATE_GUEST_NAME"))
                .andExpect(jsonPath("$.message").value("같은 이름의 임시 멤버가 이미 있어요."));
        String added = as(OWNER)
                .perform(post("/v1/rosters/" + rosterId + "/guests")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"다은\", \"positionIds\": [\"barista\"]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.guest").value(true))
                .andExpect(jsonPath("$.name").value("다은"))
                .andExpect(jsonPath("$.photoUrl").doesNotExist())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String daeunId = json.readTree(added).get("memberId").asText();
        as(OWNER)
                .perform(put("/v1/rosters/" + rosterId + "/guests/" + daeunId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"김다은\", \"positionIds\": [], \"weeklyMaxDays\": 2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("김다은"))
                .andExpect(jsonPath("$.weeklyMaxDays").value(2));
        as(PEOPLE.get(1))
                .perform(post("/v1/rosters/" + rosterId + "/guests")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"하은\"}"))
                .andExpect(status().isForbidden());

        as(OWNER)
                .perform(put("/v1/rosters/" + rosterId + "/guest-pairs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"pairs": [{"kind": "APART", "first": {"memberId": "%s"}, "second": {"memberId": "%s"}}]}
                                """
                                        .formatted(guestId, daeunId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rules.pairs.length()").value(1))
                .andExpect(jsonPath("$.rules.pairs[0].kind").value("APART"))
                .andExpect(jsonPath("$.rules.pairs[0].firstMemberId").value(guestId));
        as(OWNER)
                .perform(put("/v1/rosters/" + rosterId + "/guest-pairs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"pairs": [{"kind": "APART", "first": {"userId": "%s"}, "second": {"userId": "%s"}}]}
                                """
                                        .formatted(minji, PEOPLE.get(1))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ROSTER_RULES_INVALID_PAIR"));

        as(OWNER).perform(post("/v1/rosters/" + rosterId + "/start")).andExpect(status().isOk());
        as(OWNER)
                .perform(put("/v1/rosters/" + rosterId + "/assignments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paint(UUID.fromString(guestId), "2026-12-01")))
                .andExpect(status().isOk());
        as(OWNER)
                .perform(get("/v1/rosters/" + rosterId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignments[0].userId").value(guestId))
                .andExpect(jsonPath("$.assignments[0].memberId").value(guestId))
                .andExpect(jsonPath("$.assignments[0].guest").value(true));

        as(OWNER)
                .perform(delete("/v1/rosters/" + rosterId + "/guests/" + daeunId))
                .andExpect(status().isNoContent());
        as(OWNER)
                .perform(delete("/v1/rosters/" + rosterId + "/guests/" + daeunId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ROSTER_NOT_ROSTER_MEMBER"));
    }

    /** 회원으로 전환(임시 멤버 서버 3) — 미리 보기의 수, 확인한 위반 수, 같은 근무 멤버 번호로 회원 줄, 다시 보내도 그대로. */
    @Test
    void convertsAGuestIntoATeamMemberKeepingTheMemberId() throws Exception {
        String templateId = createTemplate();
        UUID minji = PEOPLE.get(0);
        UUID kim = PEOPLE.get(5);
        String created = as(OWNER)
                .perform(post("/v1/teams/" + TEAM + "/rosters")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"title": "12월 근무표", "startDate": "2026-12-01", "endDate": "2026-12-31", "mode": "DIRECT",
                                 "templateId": "%s", "members": [{"userId": "%s", "positionIds": ["barista"]}],
                                 "guests": [{"name": "유진", "positionIds": ["barista"]}]}
                                """
                                        .formatted(templateId, minji)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        com.fasterxml.jackson.databind.JsonNode roster = json.readTree(created);
        String rosterId = roster.get("id").asText();
        String guestId = null;
        for (com.fasterxml.jackson.databind.JsonNode member : roster.get("members")) {
            if (member.get("guest").asBoolean()) {
                guestId = member.get("memberId").asText();
            }
        }

        as(OWNER)
                .perform(get("/v1/rosters/" + rosterId + "/members/" + guestId + "/conversion")
                        .param("targetUserId", kim.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.published").value(false))
                .andExpect(jsonPath("$.upcomingShifts").value(0))
                .andExpect(jsonPath("$.violations.length()").value(0));
        as(OWNER)
                .perform(post("/v1/rosters/" + rosterId + "/members/" + guestId + "/convert")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetUserId\": \"%s\"}".formatted(minji)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ROSTER_ALREADY_ROSTER_MEMBER"))
                .andExpect(jsonPath("$.message").value("이미 이 근무표에 있는 멤버예요."));
        as(PEOPLE.get(1))
                .perform(post("/v1/rosters/" + rosterId + "/members/" + guestId + "/convert")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetUserId\": \"%s\"}".formatted(kim)))
                .andExpect(status().isForbidden());

        for (int repeat = 0; repeat < 2; repeat++) {
            as(OWNER)
                    .perform(post("/v1/rosters/" + rosterId + "/members/" + guestId + "/convert")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"targetUserId\": \"%s\", \"seenViolations\": 0}".formatted(kim)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.members.length()").value(2))
                    .andExpect(jsonPath("$.members[?(@.guest == true)]").isEmpty())
                    .andExpect(jsonPath("$.members[?(@.memberId == '%s')].userId".formatted(guestId))
                            .value(kim.toString()));
        }
        as(OWNER)
                .perform(get("/v1/rosters/" + rosterId + "/members/" + minji + "/conversion")
                        .param("targetUserId", PEOPLE.get(6).toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ROSTER_NOT_ROSTER_MEMBER"));
    }

    @Test
    void createsStartsPaintsAndChecksARoster() throws Exception {
        String templateId = createTemplate();
        UUID minji = PEOPLE.get(0);
        String created = as(OWNER)
                .perform(post("/v1/teams/" + TEAM + "/rosters")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rosterBody(templateId, List.of(minji, PEOPLE.get(1)))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.publishedRevision").value(0))
                .andExpect(jsonPath("$.draftRevision").value(1))
                .andExpect(jsonPath("$.members.length()").value(2))
                .andExpect(jsonPath("$.members[0].joined").value("START"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String rosterId = json.readTree(created).get("id").asText();

        as(OWNER)
                .perform(put("/v1/rosters/" + rosterId + "/assignments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paint(minji, "2026-12-01")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROSTER_NOT_EDITING"));

        as(OWNER)
                .perform(post("/v1/rosters/" + rosterId + "/start"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROSTER_PRECHECK_FAILED"))
                .andExpect(jsonPath("$.details[0].shortage").value(true))
                .andExpect(jsonPath("$.details[0].weeks[0].weekStart").value("2026-11-30"));
        for (UUID more : PEOPLE.subList(2, 4)) {
            as(OWNER)
                    .perform(put("/v1/rosters/" + rosterId + "/members/" + more)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"positionIds\": [\"barista\"]}"))
                    .andExpect(status().isOk());
        }

        as(OWNER)
                .perform(post("/v1/rosters/" + rosterId + "/start"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EDITING"));

        as(OWNER)
                .perform(put("/v1/rosters/" + rosterId + "/assignments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paint(minji, "2026-12-01")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shortages[?(@.date == '2026-12-01' && @.shiftId == 'open')]")
                        .isEmpty())
                .andExpect(jsonPath("$.tallies[?(@.userId == '" + minji + "')].shifts")
                        .value(1))
                .andExpect(jsonPath("$.openWarnings").isNumber());

        as(OWNER)
                .perform(get("/v1/rosters/" + rosterId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignments[0].userId").value(minji.toString()))
                .andExpect(jsonPath("$.assignments[0].origin").value("MANUAL"))
                .andExpect(jsonPath("$.rules.shifts.length()").value(2));

        as(OWNER)
                .perform(get("/v1/rosters/" + rosterId + "/candidates")
                        .param("date", "2026-12-02")
                        .param("shiftId", "open")
                        .param("positionId", "barista"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.required").value(1))
                .andExpect(jsonPath("$.candidates[0].kind").value("CAN_ADD"));

        as(OWNER)
                .perform(get("/v1/rosters/" + rosterId + "/precheck"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.weeks[0].weekStart").value("2026-11-30"))
                .andExpect(jsonPath("$.nights[0].month").value("2026-12"));

        as(OWNER).perform(delete("/v1/rosters/" + rosterId)).andExpect(status().isNoContent());
        as(OWNER)
                .perform(get("/v1/rosters/" + rosterId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ROSTER_NOT_FOUND"));
    }

    @Test
    void patchesTheRostersDetailsAndRefusesBadInputWithRosterCodes() throws Exception {
        String templateId = createTemplate();
        UUID minji = PEOPLE.get(0);
        String created = as(OWNER)
                .perform(post("/v1/teams/" + TEAM + "/rosters")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rosterBody(templateId, PEOPLE.subList(0, 4))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reminderMinutesBefore.length()").value(0))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String rosterId = json.readTree(created).get("id").asText();

        as(OWNER)
                .perform(patch("/v1/rosters/" + rosterId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"12월 홀\", \"location\": \"성수점\", \"notes\": \"앞치마\","
                                + " \"reminderMinutesBefore\": [60, 60, 10]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("12월 홀"))
                .andExpect(jsonPath("$.location").value("성수점"))
                .andExpect(jsonPath("$.notes").value("앞치마"))
                .andExpect(jsonPath("$.reminderMinutesBefore.length()").value(2));
        as(OWNER)
                .perform(patch("/v1/rosters/" + rosterId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"location\": \"\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.location").doesNotExist())
                .andExpect(jsonPath("$.notes").value("앞치마"));
        as(OWNER)
                .perform(patch("/v1/rosters/" + rosterId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reminderMinutesBefore\": [999999]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ROSTER_INVALID_REMINDER"));
        as(minji)
                .perform(patch("/v1/rosters/" + rosterId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"멤버가 바꿈\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TEAM_OWNER_ONLY"));
        as(OWNER).perform(post("/v1/rosters/" + rosterId + "/start")).andExpect(status().isOk());

        as(OWNER)
                .perform(put("/v1/rosters/" + rosterId + "/assignments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"days": [{"userId": "%s", "date": "2026-12-01",
                                           "shifts": [{"shiftId": "nope", "positionId": "barista"}]}]}
                                """
                                        .formatted(minji)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ROSTER_UNKNOWN_SHIFT"));
        as(OWNER)
                .perform(put("/v1/rosters/" + rosterId + "/day-demands/2026-12-01")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"entries\": [{\"shiftId\": \"open\", \"positionId\": \"cook\", \"count\": 1}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ROSTER_UNKNOWN_POSITION"));
        as(OWNER)
                .perform(put("/v1/rosters/" + rosterId + "/members/" + minji)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"positionIds\": [\"cook\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ROSTER_UNKNOWN_POSITION"));

        // 칠하기로는 허용(waived)을 정할 수 없다 — 허용은 /waivers만. forced는 표시로 남는다.
        as(OWNER)
                .perform(put("/v1/rosters/" + rosterId + "/assignments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"days": [{"userId": "%s", "date": "2026-12-01",
                                           "shifts": [{"shiftId": "open", "positionId": "barista",
                                                       "forced": true}]}]}
                                """
                                        .formatted(minji)))
                .andExpect(status().isOk());
        as(OWNER)
                .perform(get("/v1/rosters/" + rosterId))
                .andExpect(jsonPath("$.assignments[0].forced").value(true))
                .andExpect(jsonPath("$.assignments[0].waived").value(false));
    }

    @Test
    void listsTeamPeopleWithRealNamesForTheOwnerOnly() throws Exception {
        UUID blockedByOwner = PEOPLE.get(2);
        blocks.add(new UserBlock(OWNER, blockedByOwner, NOW));
        names.nicknames.put(blockedByOwner, "차단한 사람");

        as(OWNER)
                .perform(get("/v1/teams/" + TEAM + "/roster-people"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(PEOPLE.size() + 1))
                .andExpect(jsonPath("$[0].userId").value(OWNER.toString()))
                .andExpect(jsonPath("$[?(@.userId == '" + blockedByOwner + "')].name")
                        .value("차단한 사람"))
                .andExpect(jsonPath("$[?(@.userId == '" + blockedByOwner + "')].blocked")
                        .value(true));
        as(PEOPLE.get(0))
                .perform(get("/v1/teams/" + TEAM + "/roster-people"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TEAM_OWNER_ONLY"));
    }

    @Test
    void publishesWithConfirmedWarningsAndShowsItOnlyToTheRostersMembers() throws Exception {
        String templateId = createTemplate();
        UUID minji = PEOPLE.get(0);
        UUID outsider = PEOPLE.get(9);
        String created = as(OWNER)
                .perform(post("/v1/teams/" + TEAM + "/rosters")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rosterBody(templateId, PEOPLE.subList(0, 4))))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String rosterId = json.readTree(created).get("id").asText();
        as(OWNER).perform(post("/v1/rosters/" + rosterId + "/start")).andExpect(status().isOk());
        as(OWNER)
                .perform(put("/v1/rosters/" + rosterId + "/assignments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paint(minji, "2026-12-01")))
                .andExpect(status().isOk());

        as(minji)
                .perform(get("/v1/teams/" + TEAM + "/roster-cards"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cards.length()").value(0));
        as(minji)
                .perform(get("/v1/rosters/" + rosterId + "/published"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ROSTER_NOT_FOUND"));

        String refused = as(OWNER)
                .perform(post("/v1/rosters/" + rosterId + "/publish")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"timezone\": \"Asia/Seoul\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROSTER_WARNINGS_UNCONFIRMED"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        int open =
                json.readTree(refused).get("details").get(0).get("openWarnings").asInt();

        as(OWNER)
                .perform(post("/v1/rosters/" + rosterId + "/publish")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"timezone\": \"Asia/Seoul\", \"confirmedOpenWarnings\": " + open + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.publishedRevision").value(1))
                .andExpect(jsonPath("$.draftRevision").value(2))
                .andExpect(jsonPath("$.timezone").value("Asia/Seoul"))
                .andExpect(jsonPath("$.openWarnings").value(open))
                .andExpect(jsonPath("$.createdShifts").value(1))
                .andExpect(jsonPath("$.notifiedMembers").value(4));

        as(minji)
                .perform(get("/v1/rosters/" + rosterId + "/published"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignments.length()").value(1))
                .andExpect(jsonPath("$.timezone").value("Asia/Seoul"))
                .andExpect(jsonPath("$.rules.shifts.length()").value(2))
                .andExpect(jsonPath("$.rules.conditions.length()").value(0))
                .andExpect(jsonPath("$.rules.pairs.length()").value(0));
        as(OWNER)
                .perform(get("/v1/rosters/" + rosterId + "/published"))
                .andExpect(jsonPath("$.rules.conditions.length()").value(16));
        as(minji)
                .perform(get("/v1/rosters/" + rosterId))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TEAM_OWNER_ONLY"));
        as(minji)
                .perform(get("/v1/rosters/" + rosterId + "/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workDays").value(1))
                .andExpect(jsonPath("$.workedMinutes").value(420));
        as(PEOPLE.get(1))
                .perform(get("/v1/rosters/" + rosterId + "/day").param("date", "2026-12-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shifts[0].code").value("D"))
                .andExpect(jsonPath("$.shifts[0].headcount").value(1))
                .andExpect(jsonPath("$.shifts[0].people[0].userId").value(minji.toString()));
        for (String path : List.of("/published", "/me", "/day")) {
            as(outsider)
                    .perform(get("/v1/rosters/" + rosterId + path))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("ROSTER_NOT_FOUND"));
        }

        as(OWNER)
                .perform(get("/v1/teams/" + TEAM + "/roster-cards"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cards[0].state").value("PUBLISHED"))
                .andExpect(jsonPath("$.cards[0].today.date").value("2026-11-20"))
                .andExpect(jsonPath("$.cards[0].myNext").doesNotExist())
                .andExpect(jsonPath("$.pastCount").value(0));
        as(minji)
                .perform(get("/v1/teams/" + TEAM + "/roster-cards"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cards[0].myNext.code").value("D"))
                .andExpect(jsonPath("$.cards[0].myNext.date").value("2026-12-01"))
                .andExpect(jsonPath("$.cards[0].myNext.ongoing").value(false))
                .andExpect(jsonPath("$.cards[0].myNext.positionName").value("바리스타"))
                .andExpect(jsonPath("$.cards[0].myWorkDays").value(1))
                .andExpect(jsonPath("$.cards[0].myWeekendDays").value(0));
        as(outsider)
                .perform(get("/v1/teams/" + TEAM + "/roster-cards"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cards.length()").value(0));

        as(OWNER)
                .perform(delete("/v1/rosters/" + rosterId + "/members/" + minji))
                .andExpect(status().isNoContent());
        as(minji).perform(get("/v1/rosters/" + rosterId + "/published")).andExpect(status().isNotFound());
        as(minji)
                .perform(get("/v1/teams/" + TEAM + "/roster-cards"))
                .andExpect(jsonPath("$.cards.length()").value(0));
        org.assertj.core.api.Assertions.assertThat(calendar.live).isEmpty();
    }

    /**
     * 차단만으로는 근무표에서 빠지지 않는다(2026-10-30). 근무할 멤버가 보는 사람 줄에서는 차단 관계인 사람(어느 쪽이든)의 이름·사진만 빠지고
     * 칸·근무·사람 수는 그대로다. 모임장은 차단 관계여도 이름을 본다. 차단과 상관없는 멤버는 둘 다 본다.
     */
    @Test
    void aBlockHidesNamesBetweenThePairButNotFromTheOwnerOrOthers() throws Exception {
        UUID a = PEOPLE.get(0);
        UUID b = PEOPLE.get(1);
        UUID c = PEOPLE.get(2);
        names.nicknames.put(a, "민지");
        names.nicknames.put(b, "서연");
        names.nicknames.put(c, "하준");
        String rosterId = publishedTodayFor(List.of(a, b, c));
        blocks.add(new UserBlock(a, b, NOW));

        // A가 B를 차단했다 — A에게 B는 이름 없이 blocked
        as(a).perform(get("/v1/rosters/" + rosterId + "/published"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.members.length()").value(8))
                .andExpect(jsonPath("$.assignments.length()").value(3))
                .andExpect(
                        jsonPath("$.members[?(@.userId == '" + b + "')].name").value((Object) null))
                .andExpect(jsonPath("$.members[?(@.userId == '" + b + "')].blocked")
                        .value(true))
                .andExpect(
                        jsonPath("$.members[?(@.userId == '" + a + "')].name").value("민지"))
                .andExpect(
                        jsonPath("$.members[?(@.userId == '" + c + "')].name").value("하준"));
        as(a).perform(get("/v1/rosters/" + rosterId + "/day").param("date", TODAY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shifts[0].headcount").value(3))
                .andExpect(jsonPath("$.shifts[0].people.length()").value(3))
                .andExpect(jsonPath("$.shifts[0].people[?(@.userId == '" + b + "')].name")
                        .value((Object) null))
                .andExpect(jsonPath("$.shifts[0].people[?(@.userId == '" + b + "')].blocked")
                        .value(true))
                .andExpect(jsonPath("$.shifts[0].people[?(@.userId == '" + c + "')].name")
                        .value("하준"));
        as(a).perform(get("/v1/teams/" + TEAM + "/roster-cards"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cards[0].today.shifts[0].headcount").value(3))
                .andExpect(jsonPath("$.cards[0].today.shifts[0].people[?(@.userId == '" + b + "')].name")
                        .value((Object) null))
                .andExpect(jsonPath("$.cards[0].today.shifts[0].people[?(@.userId == '" + c + "')].name")
                        .value("하준"));

        // B는 A에게 차단당했다 — A는 이름 없이 보이고 blocked는 거짓(차단당한 사실을 드러내지 않는다)
        as(b).perform(get("/v1/rosters/" + rosterId + "/published"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignments.length()").value(3))
                .andExpect(
                        jsonPath("$.members[?(@.userId == '" + a + "')].name").value((Object) null))
                .andExpect(jsonPath("$.members[?(@.userId == '" + a + "')].blocked")
                        .value(false))
                .andExpect(
                        jsonPath("$.members[?(@.userId == '" + c + "')].name").value("하준"));
        as(b).perform(get("/v1/rosters/" + rosterId + "/day").param("date", TODAY))
                .andExpect(jsonPath("$.shifts[0].headcount").value(3))
                .andExpect(jsonPath("$.shifts[0].people[?(@.userId == '" + a + "')].name")
                        .value((Object) null))
                .andExpect(jsonPath("$.shifts[0].people[?(@.userId == '" + a + "')].blocked")
                        .value(false));
        as(b).perform(get("/v1/teams/" + TEAM + "/roster-cards"))
                .andExpect(jsonPath("$.cards[0].today.shifts[0].headcount").value(3))
                .andExpect(jsonPath("$.cards[0].today.shifts[0].people[?(@.userId == '" + a + "')].name")
                        .value((Object) null));

        // 모임장은 둘 다 이름으로 본다 — 게시된 표·하루·카드·다듬기 모두
        for (MockMvc viewer : List.of(as(OWNER), as(c))) {
            viewer.perform(get("/v1/rosters/" + rosterId + "/published"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.members[?(@.userId == '" + a + "')].name")
                            .value("민지"))
                    .andExpect(jsonPath("$.members[?(@.userId == '" + b + "')].name")
                            .value("서연"))
                    .andExpect(jsonPath("$.members[?(@.userId == '" + b + "')].blocked")
                            .value(false));
            viewer.perform(get("/v1/rosters/" + rosterId + "/day").param("date", TODAY))
                    .andExpect(jsonPath("$.shifts[0].people[?(@.userId == '" + a + "')].name")
                            .value("민지"))
                    .andExpect(jsonPath("$.shifts[0].people[?(@.userId == '" + b + "')].name")
                            .value("서연"));
            viewer.perform(get("/v1/teams/" + TEAM + "/roster-cards"))
                    .andExpect(jsonPath("$.cards[0].today.shifts[0].people[?(@.userId == '" + a + "')].name")
                            .value("민지"))
                    .andExpect(jsonPath("$.cards[0].today.shifts[0].people[?(@.userId == '" + b + "')].name")
                            .value("서연"));
        }
        as(OWNER)
                .perform(get("/v1/rosters/" + rosterId))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.members[?(@.userId == '" + a + "')].name").value("민지"))
                .andExpect(
                        jsonPath("$.members[?(@.userId == '" + b + "')].name").value("서연"));
    }

    /**
     * 빠진 줄의 이름(사용자 10-30) — 게시된 근무표에서 모임장이 뺀 사람은 모임에 그대로라 이름과 removed(앱의 "근무표에서 빠짐")로, 모임을 떠난
     * 사람만 이름 없는 "탈퇴한 멤버"로 남는다. 뺀 사람의 이름에도 보는 사람의 차단 가림은 그대로 걸린다. 다시 넣으면 표시가 빠진다.
     */
    @Test
    void aRemovedRowKeepsItsNameButADepartedRowDoesNot() throws Exception {
        UUID a = PEOPLE.get(0);
        UUID b = PEOPLE.get(1);
        UUID c = PEOPLE.get(2);
        names.nicknames.put(a, "민지");
        names.nicknames.put(b, "서연");
        names.nicknames.put(c, "하준");
        String rosterId = publishedTodayFor(List.of(a, b, c));
        as(OWNER).perform(delete("/v1/rosters/" + rosterId + "/members/" + b)).andExpect(status().isNoContent());
        members.departTeam(TEAM, c);

        as(OWNER)
                .perform(get("/v1/rosters/" + rosterId + "/published"))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.members[?(@.userId == '" + b + "')].left").value(true))
                .andExpect(jsonPath("$.members[?(@.userId == '" + b + "')].removed")
                        .value(true))
                .andExpect(
                        jsonPath("$.members[?(@.userId == '" + b + "')].name").value("서연"))
                .andExpect(
                        jsonPath("$.members[?(@.userId == '" + c + "')].left").value(true))
                .andExpect(jsonPath("$.members[?(@.userId == '" + c + "')].removed")
                        .value(false))
                .andExpect(
                        jsonPath("$.members[?(@.userId == '" + c + "')].name").value((Object) null))
                .andExpect(jsonPath("$.members[?(@.userId == '" + a + "')].removed")
                        .value(false));
        as(a).perform(get("/v1/rosters/" + rosterId + "/published"))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.members[?(@.userId == '" + b + "')].name").value("서연"))
                .andExpect(jsonPath("$.members[?(@.userId == '" + b + "')].blocked")
                        .value(false));

        blocks.add(new UserBlock(a, b, NOW));
        as(a).perform(get("/v1/rosters/" + rosterId + "/published"))
                .andExpect(
                        jsonPath("$.members[?(@.userId == '" + b + "')].name").value((Object) null))
                .andExpect(jsonPath("$.members[?(@.userId == '" + b + "')].blocked")
                        .value(true))
                .andExpect(jsonPath("$.members[?(@.userId == '" + b + "')].removed")
                        .value(true));

        as(OWNER)
                .perform(put("/v1/rosters/" + rosterId + "/members/" + b)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"positionIds\": [\"barista\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.left").value(false))
                .andExpect(jsonPath("$.removed").value(false))
                .andExpect(jsonPath("$.name").value("서연"));
    }

    /** 오늘(11월 20일)을 낀 근무표(근무할 멤버 여덟)에 고른 사람을 모두 오늘 오픈에 넣어 게시한다. */
    private String publishedTodayFor(List<UUID> painted) throws Exception {
        String templateId = createTemplate();
        String created = as(OWNER)
                .perform(post("/v1/teams/" + TEAM + "/rosters")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rosterBody(templateId, PEOPLE.subList(0, 8))
                                .replace("2026-12-01", "2026-11-16")
                                .replace("2026-12-31", "2026-11-30")))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String rosterId = json.readTree(created).get("id").asText();
        as(OWNER).perform(post("/v1/rosters/" + rosterId + "/start")).andExpect(status().isOk());
        for (UUID member : painted) {
            as(OWNER)
                    .perform(put("/v1/rosters/" + rosterId + "/assignments")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(paint(member, TODAY)))
                    .andExpect(status().isOk());
        }
        String refused = as(OWNER)
                .perform(post("/v1/rosters/" + rosterId + "/publish")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"timezone\": \"Asia/Seoul\"}"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        int open = json.readTree(refused).has("details")
                ? json.readTree(refused)
                        .get("details")
                        .get(0)
                        .get("openWarnings")
                        .asInt()
                : 0;
        as(OWNER)
                .perform(post("/v1/rosters/" + rosterId + "/publish")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"timezone\": \"Asia/Seoul\", \"confirmedOpenWarnings\": " + open + "}"))
                .andExpect(status().isOk());
        return rosterId;
    }

    @Test
    void requestsRunFromOpeningToAnAcceptedAskOverHttp() throws Exception {
        String templateId = createTemplate();
        UUID minji = PEOPLE.get(0);
        List<UUID> baristas = PEOPLE.subList(0, 4);
        as(OWNER)
                .perform(post("/v1/teams/" + TEAM + "/rosters")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestsRosterBody(templateId, baristas, "2026-11-25T09:00:00Z", null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ROSTER_TIMEZONE_REQUIRED"));
        as(OWNER)
                .perform(post("/v1/teams/" + TEAM + "/rosters")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestsRosterBody(templateId, baristas, "2026-12-01T00:00:00Z", "Asia/Seoul")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ROSTER_INVALID_DEADLINE"));
        String created = as(OWNER)
                .perform(post("/v1/teams/" + TEAM + "/rosters")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestsRosterBody(templateId, baristas, "2026-11-25T09:00:00Z", "Asia/Seoul")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.mode").value("REQUESTS"))
                .andExpect(jsonPath("$.timezone").value("Asia/Seoul"))
                .andExpect(jsonPath("$.requestDeadline").value("2026-11-25T09:00:00Z"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String rosterId = json.readTree(created).get("id").asText();
        String base = "/v1/rosters/" + rosterId;

        as(minji).perform(get(base + "/requests/me")).andExpect(status().isNotFound());
        as(OWNER)
                .perform(post(base + "/open-requests"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REQUESTING"));
        as(minji)
                .perform(get(base + "/requests/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rosterId").value(rosterId))
                .andExpect(jsonPath("$.title").value("12월 근무표"))
                .andExpect(jsonPath("$.startDate").value("2026-12-01"))
                .andExpect(jsonPath("$.timezone").value("Asia/Seoul"))
                .andExpect(jsonPath("$.deadline").value("2026-11-25T09:00:00Z"))
                .andExpect(jsonPath("$.open").value(true))
                .andExpect(jsonPath("$.shifts[0].id").value("open"))
                .andExpect(jsonPath("$.shifts[0].code").value("D"))
                .andExpect(jsonPath("$.shifts[0].start").value("07:00:00"))
                .andExpect(jsonPath("$.limits.maxOffWishes").value(4))
                .andExpect(jsonPath("$.limits.maxUnavailable").value(15))
                .andExpect(jsonPath("$.request.days.length()").value(0))
                .andExpect(jsonPath("$.request.submittedAt").doesNotExist());
        as(minji)
                .perform(put(base + "/requests/me")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(offWishes(5)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ROSTER_TOO_MANY_OFF_WISHES"))
                .andExpect(jsonPath("$.details[0].limit").value(4));
        as(minji)
                .perform(
                        put(base + "/requests/me")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                {"days": [{"date": "2026-12-03", "kind": "UNAVAILABLE"},
                                          {"date": "2026-12-01", "kind": "SHIFT_WISH", "shiftId": "open"}],
                                 "desiredShiftCount": 10, "note": "주말엔 쉬고 싶어요"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.request.days[0].date").value("2026-12-01"))
                .andExpect(jsonPath("$.request.days[0].kind").value("SHIFT_WISH"))
                .andExpect(jsonPath("$.request.days[0].shiftId").value("open"))
                .andExpect(jsonPath("$.request.days[1].kind").value("UNAVAILABLE"))
                .andExpect(jsonPath("$.request.desiredShiftCount").value(10))
                .andExpect(jsonPath("$.request.note").value("주말엔 쉬고 싶어요"))
                .andExpect(jsonPath("$.request.submittedAt").value("2026-11-20T03:00:00Z"));
        as(PEOPLE.get(10))
                .perform(get(base + "/requests/me"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ROSTER_NOT_FOUND"));

        as(OWNER)
                .perform(get(base + "/requests"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deadline").value("2026-11-25T09:00:00Z"))
                .andExpect(jsonPath("$.open").value(true))
                .andExpect(jsonPath("$.submittedCount").value(1))
                .andExpect(jsonPath("$.memberCount").value(4))
                .andExpect(jsonPath("$.members[0].userId").value(minji.toString()))
                .andExpect(jsonPath("$.members[0].blocked").value(false))
                .andExpect(jsonPath("$.members[0].submittedAt").value("2026-11-20T03:00:00Z"))
                .andExpect(jsonPath("$.members[0].unavailableCount").value(1))
                .andExpect(jsonPath("$.members[0].offWishCount").value(0))
                .andExpect(jsonPath("$.members[0].shiftWishCount").value(1))
                .andExpect(jsonPath("$.members[0].desiredShiftCount").value(10))
                .andExpect(jsonPath("$.members[0].note").value("주말엔 쉬고 싶어요"))
                .andExpect(jsonPath("$.members[1].submittedAt").doesNotExist());
        as(minji)
                .perform(get(base + "/requests"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TEAM_OWNER_ONLY"));
        as(OWNER)
                .perform(get(base + "/requests/" + minji))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days.length()").value(2));
        as(OWNER)
                .perform(post(base + "/requests/remind"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.remindedCount").value(3));
        as(OWNER)
                .perform(post(base + "/requests/remind"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.remindedCount").value(0));
        as(OWNER)
                .perform(get("/v1/teams/" + TEAM + "/roster-cards"))
                .andExpect(jsonPath("$.cards[0].state").value("REQUESTING"))
                .andExpect(jsonPath("$.cards[0].submittedCount").value(1))
                .andExpect(jsonPath("$.cards[0].memberCount").value(4))
                .andExpect(jsonPath("$.cards[0].deadline").value("2026-11-25T09:00:00Z"));
        as(minji)
                .perform(get("/v1/teams/" + TEAM + "/roster-cards"))
                .andExpect(jsonPath("$.cards[0].state").value("REQUESTING"))
                .andExpect(jsonPath("$.cards[0].deadline").value("2026-11-25T09:00:00Z"))
                .andExpect(jsonPath("$.cards[0].mySubmittedAt").value("2026-11-20T03:00:00Z"))
                .andExpect(jsonPath("$.cards[0].submittedCount").doesNotExist());

        as(OWNER)
                .perform(post(base + "/close-requests"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CHOOSING"));
        as(OWNER)
                .perform(get(base + "/solve-runs/latest"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("FULL"))
                .andExpect(jsonPath("$.status").value("QUEUED"))
                .andExpect(jsonPath("$.seedOffset").value(0))
                .andExpect(jsonPath("$.timeLimitSeconds").value(10))
                .andExpect(jsonPath("$.candidates").doesNotExist());
        as(OWNER)
                .perform(get("/v1/teams/" + TEAM + "/roster-cards"))
                .andExpect(jsonPath("$.cards[0].state").value("SOLVING"));
        // 대안 고르기는 계산 시험이 본다 — 여기서는 다듬기로 두고 다듬기의 신청을 본다.
        rosters.locked(UUID.fromString(rosterId), locked -> {
            locked.updateStatus(com.jaeychoi.omnime.domain.roster.RosterStatus.EDITING, NOW);
            return null;
        });
        as(minji)
                .perform(put(base + "/requests/me")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"days\": []}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROSTER_REQUESTS_CLOSED"));
        as(OWNER)
                .perform(get(base + "/candidates")
                        .param("date", "2026-12-03")
                        .param("shiftId", "open")
                        .param("positionId", "barista"))
                .andExpect(jsonPath("$.candidates[?(@.userId == '" + minji + "')].kind")
                        .value("CANNOT"))
                .andExpect(jsonPath("$.candidates[?(@.userId == '" + minji + "')].reason")
                        .value("UNAVAILABLE"))
                .andExpect(jsonPath("$.candidates[?(@.userId == '" + minji + "')].askable")
                        .value(true));
        as(OWNER).perform(get(base + "/precheck")).andExpect(jsonPath("$.days").isArray());
        as(OWNER)
                .perform(put(base + "/assignments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paint(minji, "2026-12-03")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ROSTER_MEMBER_UNAVAILABLE"));
        as(OWNER)
                .perform(put(base + "/assignments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"days": [{"userId": "%s", "date": "2026-12-03",
                                           "shifts": [{"shiftId": "open", "positionId": "barista", "forced": true}]}]}
                                """
                                        .formatted(minji)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ROSTER_MEMBER_UNAVAILABLE"));

        String asked = as(OWNER)
                .perform(post(base + "/asks")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"userId": "%s", "date": "2026-12-03", "shiftId": "open", "positionId": "barista"}
                                """
                                        .formatted(minji)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String askId = json.readTree(asked).get("askId").asText();
        as(minji)
                .perform(get("/v1/roster-asks/" + askId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.askId").value(askId))
                .andExpect(jsonPath("$.rosterId").value(rosterId))
                .andExpect(jsonPath("$.rosterTitle").value("12월 근무표"))
                .andExpect(jsonPath("$.date").value("2026-12-03"))
                .andExpect(jsonPath("$.shift.code").value("D"))
                .andExpect(jsonPath("$.shift.name").value("오픈"))
                .andExpect(jsonPath("$.shift.start").value("07:00:00"))
                .andExpect(jsonPath("$.positionName").value("바리스타"))
                .andExpect(jsonPath("$.status").value("PENDING"));
        as(PEOPLE.get(1))
                .perform(get("/v1/roster-asks/" + askId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ROSTER_ASK_NOT_FOUND"));
        as(minji)
                .perform(post("/v1/roster-asks/" + askId + "/accept"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"));
        as(minji)
                .perform(post("/v1/roster-asks/" + askId + "/decline"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROSTER_ASK_CLOSED"));
        as(OWNER)
                .perform(get(base + "/asks"))
                .andExpect(jsonPath("$[0].askId").value(askId))
                .andExpect(jsonPath("$[0].userId").value(minji.toString()))
                .andExpect(jsonPath("$[0].status").value("ACCEPTED"))
                .andExpect(jsonPath("$[0].shiftId").value("open"));
        as(OWNER)
                .perform(get(base + "/warnings"))
                .andExpect(jsonPath("$.tallies[?(@.userId == '" + minji + "')].requestsTotal")
                        .value(1))
                .andExpect(jsonPath("$.tallies[?(@.userId == '" + minji + "')].requestsMet")
                        .value(0))
                .andExpect(jsonPath("$.tallies[?(@.userId == '" + minji + "')].unmet[0].kind")
                        .value("SHIFT_WISH"))
                .andExpect(jsonPath("$.tallies[?(@.userId == '" + minji + "')].unmet[0].shiftId")
                        .value("open"));

        org.assertj.core.api.Assertions.assertThat(requestNotices)
                .contains("opened:" + minji, "asked:" + minji, "ACCEPTED:" + minji)
                .doesNotContain("opened:" + OWNER);
    }

    /** 계산의 HTTP 계약 — 202 + runId, 상태, 대안 숫자, 미리 보기, 직접 고친 칸을 버릴 때 409, 고르기, 시간 상한, 카드. */
    @Test
    void solvesChoosesAndRefusesWhatTheServerDoesNotTrust() throws Exception {
        String templateId = createTemplate();
        UUID minji = PEOPLE.get(0);
        String created = as(OWNER)
                .perform(post("/v1/teams/" + TEAM + "/rosters")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rosterBody(templateId, PEOPLE.subList(0, 8))))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String rosterId = json.readTree(created).get("id").asText();
        String base = "/v1/rosters/" + rosterId;
        as(OWNER)
                .perform(post(base + "/solve-runs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kind\": \"FULL\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROSTER_NOT_SOLVABLE"));
        as(OWNER).perform(post(base + "/start")).andExpect(status().isOk());
        as(OWNER)
                .perform(put(base + "/assignments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paint(minji, "2026-12-01")))
                .andExpect(status().isOk());
        as(OWNER)
                .perform(get(base + "/solve-runs/latest"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ROSTER_RUN_NOT_FOUND"));
        as(PEOPLE.get(1))
                .perform(post(base + "/solve-runs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kind\": \"FULL\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TEAM_OWNER_ONLY"));
        as(OWNER)
                .perform(post(base + "/solve-runs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kind\": \"FULL\", \"timeLimitSeconds\": 61}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ROSTER_INVALID_SOLVE_REQUEST"));

        String started = as(OWNER)
                .perform(post(base + "/solve-runs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kind\": \"FULL\", \"keepManual\": false}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("QUEUED"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String runId = json.readTree(started).get("runId").asText();
        as(OWNER)
                .perform(get(base + "/solve-runs/" + runId))
                .andExpect(jsonPath("$.status").value("QUEUED"))
                .andExpect(jsonPath("$.outcome").doesNotExist());
        queued.forEach(runSolve::run);

        String run = as(OWNER)
                .perform(get(base + "/solve-runs/latest"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.runId").value(runId))
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.outcome").value("FOUND"))
                .andExpect(jsonPath("$.candidates.length()").value(5))
                .andExpect(jsonPath("$.candidates[0].character").value("BALANCED"))
                .andExpect(jsonPath("$.candidates[0].requestsMetPercent").value(100))
                .andExpect(jsonPath("$.candidates[0].countSpread").isNumber())
                .andExpect(jsonPath("$.candidates[0].weekendSpread").isNumber())
                .andExpect(jsonPath("$.candidates[0].maxConsecutive").isNumber())
                .andExpect(jsonPath("$.candidates[0].violations").isNumber())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String second =
                json.readTree(run).get("candidates").get(1).get("candidateId").asText();
        as(OWNER)
                .perform(get(base + "/candidates/" + second))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.character").value("MOST_REQUESTS"))
                .andExpect(jsonPath("$.kind").value("FULL"))
                .andExpect(jsonPath("$.assignments.length()").value(70))
                .andExpect(jsonPath("$.perMember.length()").value(8))
                .andExpect(jsonPath("$.perMember[0].unsubmitted").value(true))
                .andExpect(jsonPath("$.perMember[0].offWishMissed").value(0))
                .andExpect(jsonPath("$.perMember[0].shiftWishMissed").value(0))
                .andExpect(jsonPath("$.summary.relaxed").doesNotExist())
                .andExpect(jsonPath("$.perMember[0].blocked").value(false))
                .andExpect(jsonPath("$.differsFrom").isArray())
                .andExpect(jsonPath("$.changes").doesNotExist());
        as(OWNER)
                .perform(get("/v1/teams/" + TEAM + "/roster-cards"))
                .andExpect(jsonPath("$.cards[0].state").value("CHOOSING"))
                .andExpect(jsonPath("$.cards[0].candidateCount").value(5));
        org.assertj.core.api.Assertions.assertThat(solveNotices).containsExactly("FOUND:5");

        boolean keepsMinji = json
                .readTree(as(OWNER)
                        .perform(get(base + "/candidates/" + second))
                        .andReturn()
                        .getResponse()
                        .getContentAsString())
                .get("assignments")
                .findValuesAsText("userId")
                .stream()
                .anyMatch(id -> id.equals(minji.toString()));
        org.assertj.core.api.Assertions.assertThat(keepsMinji).isTrue();
        String draftHasEdits = as(OWNER)
                .perform(post(base + "/candidates/" + second + "/choose"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        if (json.readTree(draftHasEdits).has("code")) {
            org.assertj.core.api.Assertions.assertThat(
                            json.readTree(draftHasEdits).get("code").asText())
                    .isEqualTo("ROSTER_DRAFT_HAS_EDITS");
            org.assertj.core.api.Assertions.assertThat(json.readTree(draftHasEdits)
                            .at("/details/0/manualCells")
                            .asInt())
                    .isEqualTo(1);
            as(OWNER)
                    .perform(post(base + "/candidates/" + second + "/choose")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"discardEdits\": true}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("EDITING"))
                    .andExpect(jsonPath("$.assignments.length()").value(70));
        }
        as(OWNER)
                .perform(get(base))
                .andExpect(jsonPath("$.status").value("EDITING"))
                .andExpect(jsonPath("$.assignments[?(@.origin == 'SOLVER')]").isNotEmpty());
        as(OWNER)
                .perform(post(base + "/candidates/" + UUID.randomUUID() + "/choose"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ROSTER_CANDIDATE_NOT_FOUND"));
        as(OWNER)
                .perform(post(base + "/candidates/" + second + "/apply-fill"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROSTER_CANDIDATE_NOT_CHOOSABLE"));
    }

    @Test
    void unmetRequestReasonsSayOnlyCounts() {
        com.jaeychoi.omnime.domain.roster.rules.RuleBook rules =
                com.jaeychoi.omnime.domain.roster.RosterFixtures.cafe();
        java.time.LocalDate day = java.time.LocalDate.of(2026, 12, 19);
        com.jaeychoi.omnime.domain.roster.request.RequestKind off =
                com.jaeychoi.omnime.domain.roster.request.RequestKind.OFF_WISH;
        com.jaeychoi.omnime.domain.roster.request.RequestKind wish =
                com.jaeychoi.omnime.domain.roster.request.RequestKind.SHIFT_WISH;

        org.assertj.core.api.Assertions.assertThat(RosterController.reasonOf(
                        new com.jaeychoi.omnime.domain.roster.check.UnmetRequest(day, off, "open", "barista", 3, 2),
                        rules))
                .isEqualTo("그날 바리스타 휴무 희망이 3명이었어요.");
        org.assertj.core.api.Assertions.assertThat(RosterController.reasonOf(
                        new com.jaeychoi.omnime.domain.roster.check.UnmetRequest(day, off, "open", "barista", 1, 2),
                        rules))
                .isEqualTo("그날 오픈 바리스타 근무에 2명이 필요했어요.");
        org.assertj.core.api.Assertions.assertThat(RosterController.reasonOf(
                        new com.jaeychoi.omnime.domain.roster.check.UnmetRequest(day, wish, "close", null, 2, 3),
                        rules))
                .isEqualTo("그날 마감 근무를 원한 사람이 2명이었어요.");
        org.assertj.core.api.Assertions.assertThat(RosterController.reasonOf(
                        new com.jaeychoi.omnime.domain.roster.check.UnmetRequest(day, wish, "close", null, 1, 3),
                        rules))
                .isEqualTo("그날 마감 근무에 필요한 인원은 3명이었어요.");
    }

    /** 원해요는 원한 근무를 싣고, 휴무 희망은 싣지 않는다 — 휴무 희망의 shiftId는 그날 든 근무라 뜻이 다르다. */
    @Test
    void unmetCarriesTheWishedShiftOnlyForShiftWishes() {
        java.time.LocalDate day = java.time.LocalDate.of(2026, 12, 19);
        org.assertj.core.api.Assertions.assertThat(
                        RosterController.wishedShiftOf(new com.jaeychoi.omnime.domain.roster.check.UnmetRequest(
                                day,
                                com.jaeychoi.omnime.domain.roster.request.RequestKind.SHIFT_WISH,
                                "close",
                                null,
                                1,
                                3)))
                .isEqualTo("close");
        org.assertj.core.api.Assertions.assertThat(
                        RosterController.wishedShiftOf(new com.jaeychoi.omnime.domain.roster.check.UnmetRequest(
                                day,
                                com.jaeychoi.omnime.domain.roster.request.RequestKind.OFF_WISH,
                                "open",
                                "barista",
                                1,
                                2)))
                .isNull();
    }

    private static String requestsRosterBody(String templateId, List<UUID> members, String deadline, String timezone) {
        String memberJson = members.stream()
                .map(id -> "{\"userId\": \"" + id + "\", \"positionIds\": [\"barista\"]}")
                .collect(Collectors.joining(","));
        return """
                {"title": "12월 근무표", "startDate": "2026-12-01", "endDate": "2026-12-31", "mode": "REQUESTS",
                 "templateId": "%s", "members": [%s], "requestDeadline": "%s", "timezone": %s}
                """
                .formatted(templateId, memberJson, deadline, timezone == null ? "null" : "\"" + timezone + "\"");
    }

    private static String offWishes(int count) {
        return "{\"days\": ["
                + java.util.stream.IntStream.rangeClosed(1, count)
                        .mapToObj(day -> "{\"date\": \"2026-12-%02d\", \"kind\": \"OFF_WISH\"}".formatted(day))
                        .collect(Collectors.joining(","))
                + "]}";
    }

    // ---- 게시본의 칸 바꾸기(카드의 [수정하기] → [저장], 2026-10-31) ----

    @Test
    void savingPublishedCellsLandsOnThePublishedRevisionAndTellsOnlyTheChangedPeople() throws Exception {
        UUID minji = PEOPLE.get(0);
        UUID seoyeon = PEOPLE.get(1);
        String rosterId = publishedRoster(null, "2026-12-01", "2026-12-31", paint(minji, "2026-12-01"));
        int before = announced.size();

        as(OWNER)
                .perform(post("/v1/rosters/" + rosterId + "/published-cells")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cellsBody(
                                cell(minji, "2026-12-01", "open"), cell(seoyeon, "2026-12-01", "open"), false)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.published").value(true))
                .andExpect(jsonPath("$.draftKept").value(false))
                .andExpect(jsonPath("$.publishedRevision").value(2))
                .andExpect(jsonPath("$.warnings.openWarnings").isNumber());

        assertThat(announced).hasSize(before + 1);
        assertThat(announced.getLast().notices())
                .extracting(RosterNotice::userId)
                .containsExactlyInAnyOrder(minji, seoyeon);
        as(seoyeon)
                .perform(get("/v1/rosters/" + rosterId + "/day").param("date", "2026-12-01"))
                .andExpect(jsonPath("$.shifts[0].people[0].userId").value(seoyeon.toString()));
    }

    @Test
    void savingPublishedCellsIsForTheLeaderOnAPublishedRosterWithTheCellsAsTheyAre() throws Exception {
        UUID minji = PEOPLE.get(0);
        String rosterId = publishedRoster(null, "2026-12-01", "2026-12-31", paint(minji, "2026-12-01"));
        String body = cellsBody(cell(minji, "2026-12-01", "open"), cell(PEOPLE.get(1), "2026-12-01", "open"), false);

        as(minji)
                .perform(post("/v1/rosters/" + rosterId + "/published-cells")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TEAM_OWNER_ONLY"));
        as(OWNER)
                .perform(post("/v1/rosters/" + rosterId + "/published-cells")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cellsBody(
                                cell(minji, "2026-12-02", "open"), cell(PEOPLE.get(1), "2026-12-02", "open"), false)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROSTER_CELLS_CHANGED"));

        String templateId = createTemplate();
        String draft = json.readTree(as(OWNER)
                        .perform(post("/v1/teams/" + TEAM + "/rosters")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(rosterBody(templateId, PEOPLE.subList(0, 4))))
                        .andReturn()
                        .getResponse()
                        .getContentAsString())
                .get("id")
                .asText();
        as(OWNER).perform(post("/v1/rosters/" + draft + "/start")).andExpect(status().isOk());
        as(OWNER)
                .perform(post("/v1/rosters/" + draft + "/published-cells")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cellsBody(null, cell(minji, "2026-12-03", "open"), false)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROSTER_NOT_PUBLISHED"));
    }

    @Test
    void savingPublishedCellsRefusesPastDays() throws Exception {
        UUID minji = PEOPLE.get(0);
        String rosterId = publishedRoster(null, "2026-11-01", "2026-11-30", paint(minji, "2026-11-10"));

        as(OWNER)
                .perform(post("/v1/rosters/" + rosterId + "/published-cells")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cellsBody(
                                cell(minji, "2026-11-10", "open"), cell(PEOPLE.get(1), "2026-11-10", "open"), false)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROSTER_DAY_PASSED"));
    }

    @Test
    void savingPublishedCellsThatBreakARuleNeedsForced() throws Exception {
        UUID minji = PEOPLE.get(0);
        String night =
                """
                {"days": [{"userId": "%s", "date": "2026-12-01",
                           "shifts": [{"shiftId": "night", "positionId": "barista"}]}]}
                """
                        .formatted(minji);
        String rosterId = publishedRoster(
                "[{\"type\": \"MIN_REST_HOURS\", \"value\": 11, \"hard\": true}]", "2026-12-01", "2026-12-31", night);
        String body = cellsBody(null, cell(minji, "2026-12-02", "open"), false);

        as(OWNER)
                .perform(post("/v1/rosters/" + rosterId + "/published-cells")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROSTER_EDIT_BREAKS_CONDITIONS"))
                .andExpect(jsonPath("$.details[0].kind").value("MIN_REST_HOURS"));
        as(OWNER)
                .perform(post("/v1/rosters/" + rosterId + "/published-cells")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cellsBody(null, cell(minji, "2026-12-02", "open"), true)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.published").value(true));
    }

    /** 게시된 근무표 — 멤버 넷, 칠한 뒤 경고를 확인하고 게시. */
    private String publishedRoster(String conditions, String start, String end, String painted) throws Exception {
        String created = as(OWNER)
                .perform(post("/v1/teams/" + TEAM + "/roster-templates")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(templateBody(conditions)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String templateId = json.readTree(created).get("id").asText();
        String roster = as(OWNER)
                .perform(post("/v1/teams/" + TEAM + "/rosters")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rosterBody(templateId, PEOPLE.subList(0, 4))
                                .replace("2026-12-01", start)
                                .replace("2026-12-31", end)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String rosterId = json.readTree(roster).get("id").asText();
        as(OWNER).perform(post("/v1/rosters/" + rosterId + "/start")).andExpect(status().isOk());
        as(OWNER)
                .perform(put("/v1/rosters/" + rosterId + "/assignments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(painted))
                .andExpect(status().isOk());
        int open = json.readTree(as(OWNER)
                        .perform(get("/v1/rosters/" + rosterId + "/warnings"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString())
                .get("openWarnings")
                .asInt();
        as(OWNER)
                .perform(post("/v1/rosters/" + rosterId + "/publish")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"timezone\": \"Asia/Seoul\", \"confirmedOpenWarnings\": " + open + "}"))
                .andExpect(status().isOk());
        return rosterId;
    }

    private static String cell(UUID userId, String date, String shiftId) {
        return "{\"userId\": \"%s\", \"date\": \"%s\", \"shiftId\": \"%s\", \"positionId\": \"barista\"}"
                .formatted(userId, date, shiftId);
    }

    private static String cellsBody(String removed, String added, boolean forced) {
        return "{\"removed\": [" + (removed == null ? "" : removed) + "], \"added\": [" + added + "], \"forced\": "
                + forced + "}";
    }

    private String createTemplate() throws Exception {
        String created = as(OWNER)
                .perform(post("/v1/teams/" + TEAM + "/roster-templates")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(templateBody(null)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return json.readTree(created).get("id").asText();
    }

    /** 바리스타 하나, 오픈 07~15 · 나이트 22~07(야간은 정하지 않음), 오픈 바리스타 평일 1·주말 2, 나이트 1·1. */
    private static String templateBody(String conditions) {
        return """
                {"name": "카페 기본", "rules": {
                  "positions": [{"id": "barista", "name": "바리스타", "shortName": "바"}],
                  "shifts": [
                    {"id": "open", "name": "오픈", "code": "D", "start": "07:00", "end": "15:00", "breakMinutes": 60},
                    {"id": "night", "name": "나이트", "code": "N", "start": "22:00", "end": "07:00", "breakMinutes": 60}],
                  "demand": [
                    {"shiftId": "open", "positionId": "barista", "weekday": 1, "weekend": 2},
                    {"shiftId": "night", "positionId": "barista", "weekday": 1, "weekend": 1}],
                  "conditions": %s}}
                """
                .formatted(conditions == null ? "null" : conditions);
    }

    private static String rosterBody(String templateId, List<UUID> members) {
        String memberJson = members.stream()
                .map(id -> "{\"userId\": \"" + id + "\", \"positionIds\": [\"barista\"]}")
                .collect(Collectors.joining(","));
        return """
                {"title": "12월 근무표", "startDate": "2026-12-01", "endDate": "2026-12-31", "mode": "DIRECT",
                 "templateId": "%s", "members": [%s]}
                """
                .formatted(templateId, memberJson);
    }

    private static String paint(UUID userId, String date) {
        return """
                {"days": [{"userId": "%s", "date": "%s",
                           "shifts": [{"shiftId": "open", "positionId": "barista"}]}]}
                """
                .formatted(userId, date);
    }

    private MockMvc as(UUID userId) {
        return MockMvcBuilders.standaloneSetup(templateController, rosterController, requestController, solveController)
                .setCustomArgumentResolvers(new FixedAccessToken(userId, NOW))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(new ObjectMapper()
                        .findAndRegisterModules()
                        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }
}
