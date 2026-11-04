package com.jaeychoi.omnime.app.api.controller;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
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
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterLimits;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.RosterTeam;
import com.jaeychoi.omnime.domain.roster.RosterTeams;
import com.jaeychoi.omnime.domain.roster.manage.AssignRosterShifts;
import com.jaeychoi.omnime.domain.roster.manage.CheckRoster;
import com.jaeychoi.omnime.domain.roster.manage.ConvertRosterGuest;
import com.jaeychoi.omnime.domain.roster.manage.CreateRoster;
import com.jaeychoi.omnime.domain.roster.manage.DayChange;
import com.jaeychoi.omnime.domain.roster.manage.DeleteRoster;
import com.jaeychoi.omnime.domain.roster.manage.EditRosterCells;
import com.jaeychoi.omnime.domain.roster.manage.EditRosterMembers;
import com.jaeychoi.omnime.domain.roster.manage.MemberInput;
import com.jaeychoi.omnime.domain.roster.manage.NewRoster;
import com.jaeychoi.omnime.domain.roster.manage.RosterGate;
import com.jaeychoi.omnime.domain.roster.manage.SetRosterDayDemand;
import com.jaeychoi.omnime.domain.roster.manage.StartRosterEditing;
import com.jaeychoi.omnime.domain.roster.manage.UpdateRoster;
import com.jaeychoi.omnime.domain.roster.manage.ViewRosters;
import com.jaeychoi.omnime.domain.roster.publish.InMemoryRosterCalendar;
import com.jaeychoi.omnime.domain.roster.publish.PublishRoster;
import com.jaeychoi.omnime.domain.roster.publish.RosterEvents;
import com.jaeychoi.omnime.domain.roster.request.InMemoryRosterRequests;
import com.jaeychoi.omnime.domain.roster.request.RosterRequestEvents;
import com.jaeychoi.omnime.domain.roster.rules.Condition;
import com.jaeychoi.omnime.domain.roster.rules.ConditionType;
import com.jaeychoi.omnime.domain.roster.rules.Demand;
import com.jaeychoi.omnime.domain.roster.rules.HolidayMode;
import com.jaeychoi.omnime.domain.roster.rules.Position;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;
import com.jaeychoi.omnime.domain.roster.solve.InMemoryRosterSolveRuns;
import com.jaeychoi.omnime.domain.roster.swap.AnswerRosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.CloseStaleRosterSwaps;
import com.jaeychoi.omnime.domain.roster.swap.InMemoryRosterSwaps;
import com.jaeychoi.omnime.domain.roster.swap.RequestRosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.RosterBlocks;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwapEvents;
import com.jaeychoi.omnime.domain.roster.swap.ViewRosterSwaps;
import com.jaeychoi.omnime.domain.roster.template.DeleteRosterTemplate;
import com.jaeychoi.omnime.domain.roster.template.ListRosterTemplates;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplate;
import com.jaeychoi.omnime.domain.roster.template.SaveRosterTemplate;
import com.jaeychoi.omnime.domain.roster.view.ListRosterCards;
import com.jaeychoi.omnime.domain.roster.view.ViewPublishedRoster;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.team.TeamNotFoundException;
import com.jaeychoi.omnime.domain.team.TeamOwnerOnlyException;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;

/**
 * 근무 바꾸기의 HTTP 계약 — 후보·요청·답·승인의 본문과 에러 코드, 게시된 표의 {@code swap}·{@code swappedBy}, 모임장 카드의
 * {@code pendingSwapApprovals}, 근무 규칙의 {@code swap} 묶음, 대신할 사람 찾기의 {@code invitees}·{@code ROSTER_SWAP_TAKEN}·모임장에게
 * 알리기. 앱이 이 본문을 그대로 디코딩한다.
 *
 * <p>근무표는 12월 1~14일(서울), 오픈 07~15 · 마감 15~23, 반드시: 휴식 11시간 · 하루 한 근무. 민지 12일 오픈, 서연 12일 마감, 도윤 11일
 * 마감(12일 오픈을 맡으면 휴식 8시간), 준호는 쉰다.
 */
class RosterSwapControllerTest {

    private static final Instant NOW = Instant.parse("2026-11-20T03:00:00Z");
    private static final UUID TEAM = UUID.randomUUID();
    private static final UUID OWNER = UUID.randomUUID();
    private static final List<UUID> PEOPLE =
            Stream.generate(UUID::randomUUID).limit(6).toList();
    private static final UUID MINJI = PEOPLE.get(0);
    private static final UUID SEOYEON = PEOPLE.get(1);
    private static final UUID DOYUN = PEOPLE.get(2);
    private static final UUID JUNHO = PEOPLE.get(3);
    /** 모임 멤버지만 근무하지 않는다. */
    private static final UUID HAEUN = PEOPLE.get(4);

    private static final LocalDate DEC_1 = LocalDate.of(2026, 12, 1);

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

        private RosterTeam team(UUID teamId) {
            Set<UUID> members = new HashSet<>(PEOPLE);
            members.add(OWNER);
            return new RosterTeam(teamId, OWNER, members);
        }
    };
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final InMemoryRosters rosters = new InMemoryRosters();
    private final InMemoryRosterTemplates templates = new InMemoryRosterTemplates();
    private final RosterLimits limits = new RosterLimits(20, 1240, 62);
    private final RosterGate gate = new RosterGate(rosters, teams);
    private final InMemoryRosterRequests requests = new InMemoryRosterRequests();
    private final CheckRoster check = new CheckRoster(rosters, gate, (from, to) -> Set.of(), requests);
    private final InMemoryRosterCalendar calendar = new InMemoryRosterCalendar();
    private final InMemoryRosterSwaps swaps = new InMemoryRosterSwaps(rosters);
    private final InMemoryUserBlocks blocks = new InMemoryUserBlocks();
    private final BlockLenses lenses = TestLenses.over(blocks);
    private final RosterBlocks rosterBlocks = userId -> {
        Set<UUID> related = new HashSet<>();
        blocks.everything().forEach(block -> {
            if (block.blockerId().equals(userId)) {
                related.add(block.blockedId());
            } else if (block.blockedId().equals(userId)) {
                related.add(block.blockerId());
            }
        });
        return related;
    };
    private final CloseStaleRosterSwaps staleSwaps = new CloseStaleRosterSwaps(swaps, RosterSwapEvents.NONE);
    private final PublishRoster publish = new PublishRoster(rosters, gate, check, calendar, RosterEvents.NONE, clock);
    private final ViewRosterSwaps viewSwaps = new ViewRosterSwaps(rosters, gate, teams, check, swaps, rosterBlocks);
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
    private final AssignRosterShifts assign = new AssignRosterShifts(rosters, gate, check, limits, clock);
    private final RosterRequestEvents requestEvents = new RosterRequestEvents() {
        @Override
        public void opened(Roster roster, java.util.Collection<UUID> recipients) {}

        @Override
        public void due(Roster roster, java.util.Collection<UUID> recipients) {}

        @Override
        public void reminded(Roster roster, LocalDate day, java.util.Collection<UUID> recipients) {}

        @Override
        public void deadlineChanged(Roster roster, java.util.Collection<UUID> recipients) {}

        @Override
        public void asked(Roster roster, com.jaeychoi.omnime.domain.roster.ask.RosterAsk ask) {}

        @Override
        public void answered(Roster roster, com.jaeychoi.omnime.domain.roster.ask.RosterAsk ask) {}
    };
    private final RosterSwapController swapController = new RosterSwapController(
            new RequestRosterSwap(rosters, gate, check, swaps, rosterBlocks, RosterSwapEvents.NONE, clock),
            new AnswerRosterSwap(
                    rosters, gate, teams, check, swaps, rosterBlocks, publish, RosterSwapEvents.NONE, clock),
            viewSwaps,
            lookups,
            lenses);
    private final RosterController rosterController = new RosterController(
            new CreateRoster(rosters, templates, teams, limits, owner -> 500, clock),
            new ViewRosters(rosters, teams, gate),
            new EditRosterMembers(rosters, gate, templates, limits, calendar, RosterEvents.NONE, staleSwaps, clock),
            new SetRosterDayDemand(rosters, gate, limits, clock),
            new StartRosterEditing(rosters, gate, check, clock),
            assign,
            check,
            new DeleteRoster(rosters, gate, calendar, staleSwaps, clock),
            publish,
            new ViewPublishedRoster(gate, check, clock),
            new ListRosterCards(
                    rosters, teams, check, requests, new InMemoryRosterSolveRuns(), swaps, clock, viewSwaps),
            lookups,
            lenses,
            new UpdateRoster(rosters, gate, owner -> 500, requestEvents, clock),
            viewSwaps,
            new EditRosterCells(rosters, gate, check, publish, limits, clock),
            new ConvertRosterGuest(
                    rosters,
                    gate,
                    templates,
                    check,
                    new InMemoryRosterSolveRuns(),
                    calendar,
                    RosterEvents.NONE,
                    clock));
    private final RosterTemplateController templateController = new RosterTemplateController(
            new ListRosterTemplates(templates, teams),
            new SaveRosterTemplate(templates, teams, clock),
            new DeleteRosterTemplate(templates, teams, clock));
    private Roster roster;

    @BeforeEach
    void publishTheRoster() {
        names.nicknames.put(MINJI, "민지");
        names.nicknames.put(SEOYEON, "서연");
        names.nicknames.put(DOYUN, "도윤");
        names.nicknames.put(JUNHO, "준호");
        RuleBook rules = RuleBook.of(
                List.of(new Position("barista", "바리스타", "바")),
                List.of(
                        ShiftType.of("open", "오픈", "D", LocalTime.of(7, 0), LocalTime.of(15, 0), 60, null, "blue"),
                        ShiftType.of("close", "마감", "E", LocalTime.of(15, 0), LocalTime.of(23, 0), 60, null, "orange")),
                List.of(new Demand("open", "barista", 0, 0), new Demand("close", "barista", 0, 0)),
                HolidayMode.WEEKEND,
                List.of(
                        new Condition(ConditionType.MIN_REST_HOURS, 11, true),
                        new Condition(ConditionType.ONE_SHIFT_PER_DAY, null, true)),
                List.of());
        RosterTemplate template = RosterTemplate.create(TEAM, OWNER, "바꾸기", rules, NOW);
        templates.insert(template);
        Roster created = new CreateRoster(rosters, templates, teams, limits, owner -> 500, clock)
                .create(
                        OWNER,
                        TEAM,
                        new NewRoster(
                                "12월 앞 근무표",
                                DEC_1,
                                DEC_1.plusDays(13),
                                RosterMode.DIRECT,
                                template.id(),
                                null,
                                Stream.of(MINJI, SEOYEON, DOYUN, JUNHO)
                                        .map(id -> new MemberInput(id, List.of("barista"), null))
                                        .toList(),
                                List.of()));
        rosters.locked(created.id(), locked -> {
            locked.updateStatus(RosterStatus.EDITING, NOW);
            return true;
        });
        assign.replaceDays(
                OWNER,
                created.id(),
                List.of(
                        paint(MINJI, DEC_1.plusDays(11), "open"),
                        paint(SEOYEON, DEC_1.plusDays(11), "close"),
                        paint(DOYUN, DEC_1.plusDays(10), "close")));
        publish.publish(
                OWNER,
                created.id(),
                "Asia/Seoul",
                check.warnings(OWNER, created.id()).openWarnings());
        roster = rosters.find(created.id()).orElseThrow();
    }

    @Test
    void candidatesCarryTheCellTheDeadlineTheReasonsAndTheNumbers() throws Exception {
        as(MINJI)
                .perform(get("/v1/rosters/" + roster.id() + "/swap-candidates")
                        .param("date", "2026-12-12")
                        .param("shiftId", "open")
                        .param("kind", "GIVE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("GIVE"))
                .andExpect(jsonPath("$.from.userId").value(MINJI.toString()))
                .andExpect(jsonPath("$.from.shiftCode").value("D"))
                .andExpect(jsonPath("$.from.positionName").value("바리스타"))
                .andExpect(jsonPath("$.from.startAt").value("2026-12-12T07:00:00+09:00"))
                .andExpect(jsonPath("$.deadline").value("2026-12-10T22:00:00Z"))
                .andExpect(jsonPath("$.candidates.length()").value(2))
                .andExpect(jsonPath("$.candidates[0].userId").value(JUNHO.toString()))
                .andExpect(jsonPath("$.candidates[0].name").value("준호"))
                .andExpect(jsonPath("$.candidates[0].selectable").value(true))
                .andExpect(jsonPath("$.candidates[0].reason").doesNotExist())
                .andExpect(jsonPath("$.candidates[0].to").doesNotExist())
                .andExpect(jsonPath("$.candidates[0].load.workDays").value(1))
                .andExpect(jsonPath("$.candidates[0].load.consecutiveDays").value(1))
                .andExpect(jsonPath("$.candidates[0].load.weekDays").value(1))
                .andExpect(jsonPath("$.candidates[1].userId").value(DOYUN.toString()))
                .andExpect(jsonPath("$.candidates[1].selectable").value(false))
                .andExpect(jsonPath("$.candidates[1].reason").value("BREAKS_CONDITIONS"))
                .andExpect(jsonPath("$.candidates[1].violations[0].kind").value("MIN_REST_HOURS"))
                .andExpect(jsonPath("$.candidates[1].violations[0].userIds[0]").value(DOYUN.toString()))
                .andExpect(jsonPath("$.candidates[1].violations[0].limit").value(11))
                .andExpect(jsonPath("$.candidates[1].violations[0].actual").value(8));
        as(MINJI)
                .perform(get("/v1/rosters/" + roster.id() + "/swap-candidates")
                        .param("date", "2026-12-12")
                        .param("shiftId", "open")
                        .param("kind", "SWAP"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.candidates.length()").value(2))
                .andExpect(jsonPath("$.candidates[?(@.userId == '%s')].to.date", SEOYEON)
                        .value(hasItem("2026-12-12")))
                .andExpect(jsonPath("$.candidates[?(@.userId == '%s')].to.shiftId", SEOYEON)
                        .value(hasItem("close")))
                .andExpect(jsonPath("$.candidates[?(@.userId == '%s')].to.endAt", SEOYEON)
                        .value(hasItem("2026-12-12T23:00:00+09:00")))
                .andExpect(jsonPath("$.candidates[?(@.userId == '%s')].to.shiftId", DOYUN)
                        .value(hasItem("close")));
        as(HAEUN)
                .perform(get("/v1/rosters/" + roster.id() + "/swap-candidates")
                        .param("date", "2026-12-12")
                        .param("shiftId", "open")
                        .param("kind", "GIVE"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ROSTER_NOT_FOUND"));
    }

    @Test
    void aSwapGoesThroughAcceptAndApprovalAndMarksThePublishedTable() throws Exception {
        String created = as(MINJI)
                .perform(post("/v1/rosters/" + roster.id() + "/swaps")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"kind": "SWAP", "from": {"date": "2026-12-12", "shiftId": "open"},
                                 "to": {"date": "2026-12-12", "shiftId": "close"},
                                 "targetUserId": "%s", "message": "토요일 저녁에 일이 생겼어요"}
                                """
                                        .formatted(SEOYEON)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.kind").value("SWAP"))
                .andExpect(jsonPath("$.status").value("PENDING_ACCEPT"))
                .andExpect(jsonPath("$.rosterId").value(roster.id().toString()))
                .andExpect(jsonPath("$.teamId").value(TEAM.toString()))
                .andExpect(jsonPath("$.rosterTitle").value("12월 앞 근무표"))
                .andExpect(jsonPath("$.requester.userId").value(MINJI.toString()))
                .andExpect(jsonPath("$.requester.name").value("민지"))
                .andExpect(jsonPath("$.target.name").value("서연"))
                .andExpect(jsonPath("$.message").value("토요일 저녁에 일이 생겼어요"))
                .andExpect(jsonPath("$.deadline").value("2026-12-10T22:00:00Z"))
                .andExpect(jsonPath("$.ownerApproval").value(true))
                .andExpect(jsonPath("$.forced").value(false))
                .andExpect(jsonPath("$.draftKept").doesNotExist())
                .andExpect(jsonPath("$.cells[0].side").value("FROM"))
                .andExpect(jsonPath("$.cells[0].cell.userId").value(MINJI.toString()))
                .andExpect(jsonPath("$.cells[1].side").value("TO"))
                .andExpect(jsonPath("$.cells[1].cell.shiftName").value("마감"))
                .andExpect(jsonPath("$.check.violations.length()").value(0))
                .andExpect(jsonPath("$.check.target.workDays").value(1))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String swapId = new ObjectMapper().readTree(created).get("id").asText();

        as(MINJI)
                .perform(get("/v1/rosters/" + roster.id() + "/published"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rules.swap.enabled").value(true))
                .andExpect(jsonPath("$.rules.swap.ownerApproval").value(true))
                .andExpect(jsonPath("$.rules.swap.lockHours").value(24))
                .andExpect(jsonPath("$.assignments[?(@.userId == '%s')].swap.id", MINJI)
                        .value(hasItem(swapId)))
                .andExpect(jsonPath("$.assignments[?(@.userId == '%s')].swap.status", MINJI)
                        .value(hasItem("PENDING_ACCEPT")))
                .andExpect(jsonPath("$.assignments[?(@.userId == '%s')].swap.counterpartName", MINJI)
                        .value(hasItem("서연")))
                .andExpect(jsonPath("$.assignments[?(@.userId == '%s')].swap.counterpartName", SEOYEON)
                        .value(hasItem("민지")));
        as(DOYUN)
                .perform(get("/v1/rosters/" + roster.id() + "/published"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignments[*].swap").isEmpty());
        as(DOYUN)
                .perform(get("/v1/roster-swaps/" + swapId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ROSTER_SWAP_NOT_FOUND"));
        as(MINJI)
                .perform(post("/v1/roster-swaps/" + swapId + "/accept"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROSTER_SWAP_NOT_ALLOWED"))
                .andExpect(jsonPath("$.details[0].status").value("PENDING_ACCEPT"));

        as(SEOYEON)
                .perform(post("/v1/roster-swaps/" + swapId + "/accept"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.acceptedAt").exists());
        as(OWNER)
                .perform(get("/v1/teams/" + TEAM + "/roster-cards"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cards[0].pendingSwapApprovals").value(1));
        as(MINJI)
                .perform(get("/v1/teams/" + TEAM + "/roster-cards"))
                .andExpect(jsonPath("$.cards[0].pendingSwapApprovals").doesNotExist());
        as(OWNER)
                .perform(get("/v1/rosters/" + roster.id() + "/swaps").param("status", "PENDING_APPROVAL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(swapId))
                .andExpect(jsonPath("$[0].draftKept").value(false))
                .andExpect(jsonPath("$[0].check.violations.length()").value(0));
        as(MINJI)
                .perform(get("/v1/rosters/" + roster.id() + "/swaps"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TEAM_OWNER_ONLY"));
        as(SEOYEON)
                .perform(post("/v1/roster-swaps/" + swapId + "/approve"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TEAM_OWNER_ONLY"));

        as(OWNER)
                .perform(post("/v1/roster-swaps/" + swapId + "/approve"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPLIED"))
                .andExpect(jsonPath("$.appliedRevision").value(2))
                .andExpect(jsonPath("$.decidedAt").exists())
                .andExpect(jsonPath("$.check").doesNotExist());
        as(DOYUN)
                .perform(get("/v1/rosters/" + roster.id() + "/published"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.publishedRevision").value(2))
                .andExpect(jsonPath("$.assignments[?(@.userId == '%s')].shiftId", MINJI)
                        .value(hasItem("close")))
                .andExpect(jsonPath("$.assignments[?(@.userId == '%s')].swappedBy.id", MINJI)
                        .value(hasItem(swapId)))
                .andExpect(jsonPath("$.assignments[?(@.userId == '%s')].swappedBy.kind", SEOYEON)
                        .value(hasItem("SWAP")))
                .andExpect(jsonPath("$.assignments[?(@.userId == '%s')].swappedBy.requesterId", SEOYEON)
                        .value(hasItem(MINJI.toString())))
                .andExpect(jsonPath("$.assignments[?(@.userId == '%s')].swappedBy", DOYUN)
                        .isEmpty())
                .andExpect(jsonPath("$.assignments[*].swap").isEmpty());
        as(OWNER)
                .perform(get("/v1/teams/" + TEAM + "/roster-cards"))
                .andExpect(jsonPath("$.cards[0].pendingSwapApprovals").value(0));
    }

    @Test
    void errorsSayWhatWentWrong() throws Exception {
        as(MINJI)
                .perform(post("/v1/rosters/" + roster.id() + "/swaps")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(give(DOYUN)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROSTER_SWAP_BREAKS_CONDITIONS"))
                .andExpect(jsonPath("$.details[0].kind").value("MIN_REST_HOURS"))
                .andExpect(jsonPath("$.details[0].limit").value(11))
                .andExpect(jsonPath("$.details[0].actual").value(8));
        as(MINJI)
                .perform(post("/v1/rosters/" + roster.id() + "/swaps")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(give(SEOYEON)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ROSTER_SWAP_TARGET_WORKS_THAT_DAY"));
        as(MINJI)
                .perform(post("/v1/rosters/" + roster.id() + "/swaps")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"from": {"date": "2026-12-12", "shiftId": "open"}, "targetUserId": "%s"}
                                """
                                        .formatted(JUNHO)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ROSTER_SWAP_INVALID_KIND"));
        as(MINJI)
                .perform(post("/v1/rosters/" + roster.id() + "/swaps")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"kind": "OPEN_CALL", "from": {"date": "2026-12-12", "shiftId": "open"}, "targetUserId": "%s"}
                                """
                                        .formatted(JUNHO)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ROSTER_SWAP_INVALID_TARGET"));
        blocks.add(new UserBlock(JUNHO, MINJI, NOW));
        as(MINJI)
                .perform(post("/v1/rosters/" + roster.id() + "/swaps")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(openCall("2026-12-12", "open")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROSTER_SWAP_NO_CANDIDATES"))
                .andExpect(jsonPath("$.message").value("맡을 수 있는 사람이 없어요."))
                .andExpect(jsonPath("$.details").doesNotExist());
        as(MINJI)
                .perform(post("/v1/rosters/" + roster.id() + "/swaps")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(give(JUNHO)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ROSTER_SWAP_INVALID_TARGET"));
        as(MINJI)
                .perform(get("/v1/rosters/" + roster.id() + "/swap-candidates")
                        .param("date", "2026-12-12")
                        .param("shiftId", "open")
                        .param("kind", "GIVE"))
                .andExpect(jsonPath("$.candidates[*].userId").value(not(hasItem(JUNHO.toString()))));
        blocks.remove(JUNHO, MINJI);

        as(MINJI)
                .perform(post("/v1/rosters/" + roster.id() + "/swaps")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(give(JUNHO)))
                .andExpect(status().isCreated());
        as(MINJI)
                .perform(post("/v1/rosters/" + roster.id() + "/swaps")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(give(JUNHO)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROSTER_SWAP_SHIFT_BUSY"))
                .andExpect(jsonPath("$.details").doesNotExist());
    }

    @Test
    void theOwnerApprovesABreakingSwapOnlyWithForced() throws Exception {
        String created = as(MINJI)
                .perform(post("/v1/rosters/" + roster.id() + "/swaps")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(give(JUNHO)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String swapId = new ObjectMapper().readTree(created).get("id").asText();
        as(JUNHO).perform(post("/v1/roster-swaps/" + swapId + "/accept")).andExpect(status().isOk());
        // 모임장이 준호에게 11일 마감을 넣어 다시 게시했다 — 12일 오픈을 맡으면 휴식 8시간.
        assign.replaceDays(OWNER, roster.id(), List.of(paint(JUNHO, DEC_1.plusDays(10), "close")));
        publish.publish(
                OWNER,
                roster.id(),
                "Asia/Seoul",
                check.warnings(OWNER, roster.id()).openWarnings());

        as(JUNHO)
                .perform(get("/v1/roster-swaps/" + swapId))
                .andExpect(jsonPath("$.check.violations[0].kind").value("MIN_REST_HOURS"));
        as(OWNER)
                .perform(post("/v1/roster-swaps/" + swapId + "/approve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROSTER_SWAP_BREAKS_CONDITIONS"));
        as(OWNER)
                .perform(post("/v1/roster-swaps/" + swapId + "/approve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"forced\": true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPLIED"))
                .andExpect(jsonPath("$.forced").value(true));
        as(OWNER)
                .perform(get("/v1/rosters/" + roster.id() + "/published"))
                .andExpect(jsonPath("$.assignments[?(@.userId == '%s' && @.date == '2026-12-12')].forced", JUNHO)
                        .value(hasItem(true)));
    }

    @Test
    void cancelDeclineAndRejectCloseTheRequest() throws Exception {
        String swapId = createGive(JUNHO);
        as(JUNHO)
                .perform(post("/v1/roster-swaps/" + swapId + "/cancel"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROSTER_SWAP_NOT_ALLOWED"));
        as(JUNHO)
                .perform(post("/v1/roster-swaps/" + swapId + "/decline"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DECLINED"));

        String again = createGive(JUNHO);
        as(MINJI)
                .perform(post("/v1/roster-swaps/" + again + "/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        String third = createGive(JUNHO);
        as(JUNHO).perform(post("/v1/roster-swaps/" + third + "/accept")).andExpect(status().isOk());
        as(OWNER)
                .perform(post("/v1/roster-swaps/" + third + "/reject"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
        as(OWNER)
                .perform(get("/v1/rosters/" + roster.id() + "/swaps"))
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].status").value("REJECTED"));
    }

    @Test
    void anOpenCallAsksEveryoneWhoCanTakeItAndTheFirstToTakeItWins() throws Exception {
        String created = as(DOYUN)
                .perform(post("/v1/rosters/" + roster.id() + "/swaps")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(openCall("2026-12-11", "close")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.kind").value("OPEN_CALL"))
                .andExpect(jsonPath("$.status").value("PENDING_ACCEPT"))
                .andExpect(jsonPath("$.requester.name").value("도윤"))
                .andExpect(jsonPath("$.target").doesNotExist())
                .andExpect(jsonPath("$.check").doesNotExist())
                .andExpect(jsonPath("$.ownerAlertedAt").doesNotExist())
                .andExpect(jsonPath("$.cells.length()").value(1))
                .andExpect(jsonPath("$.invitees.length()").value(2))
                .andExpect(jsonPath("$.invitees[*].userId").value(hasItem(SEOYEON.toString())))
                .andExpect(jsonPath("$.invitees[*].userId").value(hasItem(JUNHO.toString())))
                .andExpect(jsonPath("$.invitees[*].userId").value(not(hasItem(MINJI.toString()))))
                .andExpect(
                        jsonPath("$.invitees[?(@.userId == '%s')].name", JUNHO).value(hasItem("준호")))
                .andExpect(jsonPath("$.invitees[*].answer").value(not(hasItem("DECLINED"))))
                .andExpect(jsonPath("$.invitees[0].answeredAt").doesNotExist())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String swapId = new ObjectMapper().readTree(created).get("id").asText();

        as(JUNHO)
                .perform(get("/v1/roster-swaps/" + swapId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.invitees.length()").value(1))
                .andExpect(jsonPath("$.invitees[0].userId").value(JUNHO.toString()))
                .andExpect(jsonPath("$.invitees[0].answer").value("NONE"))
                .andExpect(jsonPath("$.check.violations.length()").value(0))
                .andExpect(jsonPath("$.check.target.workDays").value(1));
        as(MINJI)
                .perform(get("/v1/roster-swaps/" + swapId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ROSTER_SWAP_NOT_FOUND"));

        as(SEOYEON)
                .perform(post("/v1/roster-swaps/" + swapId + "/accept"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.target.userId").value(SEOYEON.toString()))
                .andExpect(jsonPath("$.invitees.length()").value(1));
        as(JUNHO)
                .perform(get("/v1/roster-swaps/" + swapId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROSTER_SWAP_TAKEN"))
                .andExpect(jsonPath("$.message").value("다른 멤버가 맡았어요."))
                .andExpect(jsonPath("$.details").doesNotExist());
        as(JUNHO)
                .perform(post("/v1/roster-swaps/" + swapId + "/accept"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROSTER_SWAP_TAKEN"));
        as(OWNER)
                .perform(get("/v1/rosters/" + roster.id() + "/swaps").param("status", "PENDING_APPROVAL"))
                .andExpect(jsonPath("$[0].invitees.length()").value(2))
                .andExpect(jsonPath("$[0].target.name").value("서연"));

        as(OWNER)
                .perform(post("/v1/roster-swaps/" + swapId + "/approve"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPLIED"));
        as(JUNHO)
                .perform(get("/v1/rosters/" + roster.id() + "/published"))
                .andExpect(jsonPath("$.assignments[?(@.userId == '%s')].date", SEOYEON)
                        .value(hasItem("2026-12-11")))
                .andExpect(jsonPath("$.assignments[?(@.userId == '%s')].swappedBy.kind", SEOYEON)
                        .value(hasItem("OPEN_CALL")));
    }

    @Test
    void everyoneDecliningClosesTheCallAndTheRequesterAlertsTheOwnerOnce() throws Exception {
        String created = as(DOYUN)
                .perform(post("/v1/rosters/" + roster.id() + "/swaps")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(openCall("2026-12-11", "close")))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String swapId = new ObjectMapper().readTree(created).get("id").asText();

        as(JUNHO)
                .perform(post("/v1/roster-swaps/" + swapId + "/decline"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_ACCEPT"))
                .andExpect(jsonPath("$.invitees[0].answer").value("DECLINED"))
                .andExpect(jsonPath("$.invitees[0].answeredAt").value("2026-11-20T03:00:00Z"));
        as(DOYUN)
                .perform(post("/v1/roster-swaps/" + swapId + "/owner-alert"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROSTER_SWAP_NOT_ALLOWED"))
                .andExpect(jsonPath("$.details[0].status").value("PENDING_ACCEPT"));
        as(SEOYEON)
                .perform(post("/v1/roster-swaps/" + swapId + "/decline"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DECLINED"));
        as(SEOYEON)
                .perform(post("/v1/roster-swaps/" + swapId + "/owner-alert"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROSTER_SWAP_NOT_ALLOWED"));
        as(MINJI).perform(post("/v1/roster-swaps/" + swapId + "/owner-alert")).andExpect(status().isNotFound());

        as(DOYUN)
                .perform(post("/v1/roster-swaps/" + swapId + "/owner-alert"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DECLINED"))
                .andExpect(jsonPath("$.ownerAlertedAt").value("2026-11-20T03:00:00Z"))
                .andExpect(jsonPath("$.invitees[*].answer").value(not(hasItem("NONE"))));
        as(DOYUN)
                .perform(post("/v1/roster-swaps/" + swapId + "/owner-alert"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROSTER_SWAP_NOT_ALLOWED"))
                .andExpect(jsonPath("$.details[0].status").value("DECLINED"));
        as(OWNER)
                .perform(get("/v1/roster-swaps/" + swapId))
                .andExpect(jsonPath("$.ownerAlertedAt").value("2026-11-20T03:00:00Z"));
        as(JUNHO)
                .perform(get("/v1/roster-swaps/" + swapId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ownerAlertedAt").doesNotExist())
                .andExpect(jsonPath("$.invitees.length()").value(1));
    }

    /**
     * 물을 사람이 없는 근무의 [모임장에게 알리기] — 서버가 0명인지 다시 세고, 한 번만 알린다. 두 번째는 처음 알린 때와 {@code alreadyAlerted}를
     * 돌려준다. 후보 보기에 {@code ownerAlertedAt}이 남는다.
     */
    @Test
    void withNobodyToAskTheRequesterAlertsTheOwnerOnce() throws Exception {
        String alert = """
                {"date": "2026-12-12", "shiftId": "open"}
                """;
        as(MINJI)
                .perform(post("/v1/rosters/" + roster.id() + "/swap-owner-alerts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(alert))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROSTER_SWAP_HAS_CANDIDATES"))
                .andExpect(jsonPath("$.message").value("맡을 수 있는 사람이 있어요. 대신할 사람 찾기로 물어봐 주세요."))
                .andExpect(jsonPath("$.details").doesNotExist());
        // 준호에게 그날 근무가 생겨 맡을 수 있는 사람이 없다(도윤은 휴식 8시간).
        rosters.locked(roster.id(), locked -> {
            locked.updateStatus(RosterStatus.EDITING, NOW);
            return true;
        });
        assign.replaceDays(OWNER, roster.id(), List.of(paint(JUNHO, DEC_1.plusDays(11), "close")));
        publish.publish(
                OWNER,
                roster.id(),
                "Asia/Seoul",
                check.warnings(OWNER, roster.id()).openWarnings());

        as(MINJI)
                .perform(post("/v1/rosters/" + roster.id() + "/swap-owner-alerts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(alert))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alertedAt").value("2026-11-20T03:00:00Z"))
                .andExpect(jsonPath("$.alreadyAlerted").value(false));
        as(MINJI)
                .perform(post("/v1/rosters/" + roster.id() + "/swap-owner-alerts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(alert))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alertedAt").value("2026-11-20T03:00:00Z"))
                .andExpect(jsonPath("$.alreadyAlerted").value(true));
        as(MINJI)
                .perform(get("/v1/rosters/" + roster.id() + "/swap-candidates")
                        .param("date", "2026-12-12")
                        .param("shiftId", "open")
                        .param("kind", "OPEN_CALL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ownerAlertedAt").value("2026-11-20T03:00:00Z"));
        as(MINJI)
                .perform(get("/v1/rosters/" + roster.id() + "/swap-candidates")
                        .param("date", "2026-12-12")
                        .param("shiftId", "open")
                        .param("kind", "GIVE"))
                .andExpect(jsonPath("$.ownerAlertedAt").doesNotExist());
        as(SEOYEON)
                .perform(post("/v1/rosters/" + roster.id() + "/swap-owner-alerts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(alert))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ROSTER_SWAP_CELL_NOT_FOUND"));
    }

    @Test
    void theRuleBookCarriesTheSwapGroupWithDefaultsAndLimits() throws Exception {
        String body =
                """
                {"name": "기본", "rules": {
                  "shifts": [{"id": "open", "name": "오픈", "code": "D", "start": "07:00", "end": "15:00"}],
                  "swap": %s}}
                """;
        as(OWNER)
                .perform(post("/v1/teams/" + TEAM + "/roster-templates")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body.formatted("null")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rules.swap.enabled").value(true))
                .andExpect(jsonPath("$.rules.swap.ownerApproval").value(true))
                .andExpect(jsonPath("$.rules.swap.lockHours").value(24));
        as(OWNER)
                .perform(post("/v1/teams/" + TEAM + "/roster-templates")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body.formatted("{\"ownerApproval\": false, \"lockHours\": 48}")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rules.swap.enabled").value(true))
                .andExpect(jsonPath("$.rules.swap.ownerApproval").value(false))
                .andExpect(jsonPath("$.rules.swap.lockHours").value(48));
        as(OWNER)
                .perform(post("/v1/teams/" + TEAM + "/roster-templates")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body.formatted("{\"lockHours\": 169}")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ROSTER_RULES_SWAP_LOCK_HOURS_OUT_OF_RANGE"));
    }

    private String createGive(UUID target) throws Exception {
        String created = as(MINJI)
                .perform(post("/v1/rosters/" + roster.id() + "/swaps")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(give(target)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return new ObjectMapper().readTree(created).get("id").asText();
    }

    private static String openCall(String date, String shiftId) {
        return """
                {"kind": "OPEN_CALL", "from": {"date": "%s", "shiftId": "%s"}, "message": "몸이 안 좋아요"}
                """
                .formatted(date, shiftId);
    }

    private static String give(UUID target) {
        return """
                {"kind": "GIVE", "from": {"date": "2026-12-12", "shiftId": "open"}, "targetUserId": "%s"}
                """
                .formatted(target);
    }

    private static DayChange paint(UUID userId, LocalDate date, String shiftId) {
        return new DayChange(userId, date, List.of(new DayChange.ShiftChoice(shiftId, "barista", false)));
    }

    /** "나에게 온 근무 바꾸기"(Q3) — 답할 것·보낸 것이 요청 상세와 같은 본문이고, 근무표 카드의 swapsToAnswer가 그 수다. */
    @Test
    void mySwapsListWhatIMustAnswerAndWhatISentAndTheCardCountsThem() throws Exception {
        String created = as(MINJI)
                .perform(post("/v1/rosters/" + roster.id() + "/swaps")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"kind": "GIVE", "from": {"date": "2026-12-12", "shiftId": "open"},
                                 "targetUserId": "%s"}
                                """
                                        .formatted(JUNHO)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String swapId = new ObjectMapper().readTree(created).get("id").asText();

        as(JUNHO)
                .perform(get("/v1/teams/" + TEAM + "/roster-swaps/mine"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.toAnswer.length()").value(1))
                .andExpect(jsonPath("$.toAnswer[0].id").value(swapId))
                .andExpect(jsonPath("$.toAnswer[0].kind").value("GIVE"))
                .andExpect(jsonPath("$.toAnswer[0].requester.name").value("민지"))
                .andExpect(jsonPath("$.toAnswer[0].cells[0].cell.shiftName").value("오픈"))
                .andExpect(jsonPath("$.toAnswer[0].check.violations.length()").value(0))
                .andExpect(jsonPath("$.sent.length()").value(0));
        as(MINJI)
                .perform(get("/v1/teams/" + TEAM + "/roster-swaps/mine"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.toAnswer.length()").value(0))
                .andExpect(jsonPath("$.sent[0].id").value(swapId))
                .andExpect(jsonPath("$.sent[0].status").value("PENDING_ACCEPT"));
        as(JUNHO)
                .perform(get("/v1/teams/" + TEAM + "/roster-cards"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cards[0].swapsToAnswer").value(1));
        as(MINJI)
                .perform(get("/v1/teams/" + TEAM + "/roster-cards"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cards[0].swapsToAnswer").value(0));
        as(OWNER)
                .perform(get("/v1/teams/" + TEAM + "/roster-cards"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cards[0].swapsToAnswer").doesNotExist());

        as(JUNHO).perform(post("/v1/roster-swaps/" + swapId + "/decline")).andExpect(status().isOk());

        as(JUNHO)
                .perform(get("/v1/teams/" + TEAM + "/roster-swaps/mine"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.toAnswer.length()").value(0));
        as(MINJI)
                .perform(get("/v1/teams/" + TEAM + "/roster-swaps/mine"))
                .andExpect(jsonPath("$.sent.length()").value(0));
        as(HAEUN)
                .perform(get("/v1/teams/" + TEAM + "/roster-swaps/mine"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.toAnswer.length()").value(0))
                .andExpect(jsonPath("$.sent.length()").value(0));
    }

    private MockMvc as(UUID userId) {
        return MockMvcBuilders.standaloneSetup(swapController, rosterController, templateController)
                .setCustomArgumentResolvers(new FixedAccessToken(userId, NOW))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(new ObjectMapper()
                        .findAndRegisterModules()
                        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }
}
