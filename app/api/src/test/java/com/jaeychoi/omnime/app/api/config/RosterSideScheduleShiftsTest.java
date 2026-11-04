package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.roster.CellKey;
import com.jaeychoi.omnime.domain.roster.InMemoryRosterTemplates;
import com.jaeychoi.omnime.domain.roster.InMemoryRosters;
import com.jaeychoi.omnime.domain.roster.LinkedCell;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterLimits;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.RosterTeam;
import com.jaeychoi.omnime.domain.roster.RosterTeams;
import com.jaeychoi.omnime.domain.roster.manage.AssignRosterShifts;
import com.jaeychoi.omnime.domain.roster.manage.CheckRoster;
import com.jaeychoi.omnime.domain.roster.manage.CreateRoster;
import com.jaeychoi.omnime.domain.roster.manage.DayChange;
import com.jaeychoi.omnime.domain.roster.manage.MemberInput;
import com.jaeychoi.omnime.domain.roster.manage.NewRoster;
import com.jaeychoi.omnime.domain.roster.manage.RosterGate;
import com.jaeychoi.omnime.domain.roster.publish.InMemoryRosterCalendar;
import com.jaeychoi.omnime.domain.roster.publish.PublishRoster;
import com.jaeychoi.omnime.domain.roster.publish.RosterEvents;
import com.jaeychoi.omnime.domain.roster.request.InMemoryRosterRequests;
import com.jaeychoi.omnime.domain.roster.rules.Demand;
import com.jaeychoi.omnime.domain.roster.rules.HolidayMode;
import com.jaeychoi.omnime.domain.roster.rules.Position;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;
import com.jaeychoi.omnime.domain.roster.swap.InMemoryRosterSwaps;
import com.jaeychoi.omnime.domain.roster.swap.RequestRosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwapEvents;
import com.jaeychoi.omnime.domain.roster.swap.SwapKind;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplate;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.team.ShiftBadge;
import com.jaeychoi.omnime.domain.schedule.team.ShiftSwap;
import com.jaeychoi.omnime.domain.schedule.team.TeamCard;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamLifecycle;
import com.jaeychoi.omnime.domain.schedule.team.TeamMemberRole;
import com.jaeychoi.omnime.domain.schedule.team.TeamMembership;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.team.TeamNotFoundException;
import com.jaeychoi.omnime.domain.team.TeamOwnerOnlyException;

/**
 * 근무 일정의 {@code team.shift.swap} — 진행 중인 근무 바꾸기는 게시된 표와 같은 범위(그 요청의 두 사람과 모임장)에만 싣고, 상대 이름은 보는
 * 사람과 차단 관계면 뺀다(모임장은 늘 본다). 민지 12일 오픈을 준호에게 넘기는 중.
 */
class RosterSideScheduleShiftsTest {

    private static final Instant NOW = Instant.parse("2026-11-20T03:00:00Z");
    private static final UUID TEAM = UUID.randomUUID();
    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID MINJI = UUID.randomUUID();
    private static final UUID SEOYEON = UUID.randomUUID();
    private static final UUID JUNHO = UUID.randomUUID();
    private static final LocalDate DEC_1 = LocalDate.of(2026, 12, 1);
    private static final LocalDate DEC_12 = DEC_1.plusDays(11);

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final InMemoryRosters rosters = new InMemoryRosters();
    private final InMemoryRosterTemplates templates = new InMemoryRosterTemplates();
    private final RosterLimits limits = new RosterLimits(20, 1240, 62);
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
            if (!Set.of(OWNER, MINJI, SEOYEON, JUNHO).contains(userId)) {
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
            return new RosterTeam(teamId, OWNER, Set.of(OWNER, MINJI, SEOYEON, JUNHO));
        }
    };
    private final RosterGate gate = new RosterGate(rosters, teams);
    private final CheckRoster check =
            new CheckRoster(rosters, gate, (from, to) -> Set.of(), new InMemoryRosterRequests());
    private final InMemoryRosterSwaps swaps = new InMemoryRosterSwaps(rosters);
    private final Set<UUID> blockedWithMinji = new HashSet<>();
    private final InMemoryScheduleMembers names = new InMemoryScheduleMembers(new InMemoryScheduleRepository());
    private final RosterSideScheduleShifts shifts = new RosterSideScheduleShifts(
            rosters,
            swaps,
            directory(),
            names,
            userId -> userId.equals(MINJI)
                    ? Set.copyOf(blockedWithMinji)
                    : blockedWithMinji.contains(userId) ? Set.of(MINJI) : Set.of());
    private Roster roster;
    private RosterSwap give;
    private UUID minjiShift;
    private UUID seoyeonShift;

    @BeforeEach
    void publishAndGive() {
        names.nicknames.putAll(Map.of(MINJI, "민지", SEOYEON, "서연", JUNHO, "준호"));
        RuleBook rules = RuleBook.of(
                List.of(new Position("barista", "바리스타", "바")),
                List.of(
                        ShiftType.of("open", "오픈", "D", LocalTime.of(7, 0), LocalTime.of(15, 0), 60, null, "blue"),
                        ShiftType.of("close", "마감", "E", LocalTime.of(15, 0), LocalTime.of(23, 0), 60, null, "orange")),
                List.of(new Demand("open", "barista", 0, 0), new Demand("close", "barista", 0, 0)),
                HolidayMode.WEEKEND,
                List.of(),
                List.of());
        RosterTemplate template = RosterTemplate.create(TEAM, OWNER, "바꾸기", rules, NOW);
        templates.insert(template);
        Roster created = new CreateRoster(rosters, templates, teams, limits, owner -> 500, clock)
                .create(
                        OWNER,
                        TEAM,
                        new NewRoster(
                                "12월 근무표",
                                DEC_1,
                                DEC_1.plusDays(13),
                                RosterMode.DIRECT,
                                template.id(),
                                null,
                                Stream.of(MINJI, SEOYEON, JUNHO)
                                        .map(id -> new MemberInput(id, List.of("barista"), null))
                                        .toList(),
                                List.of()));
        rosters.locked(created.id(), locked -> {
            locked.updateStatus(RosterStatus.EDITING, NOW);
            return true;
        });
        new AssignRosterShifts(rosters, gate, check, limits, clock)
                .replaceDays(OWNER, created.id(), List.of(paint(MINJI, "open"), paint(SEOYEON, "close")));
        PublishRoster publish =
                new PublishRoster(rosters, gate, check, new InMemoryRosterCalendar(), RosterEvents.NONE, clock);
        publish.publish(
                OWNER,
                created.id(),
                "Asia/Seoul",
                check.warnings(OWNER, created.id()).openWarnings());
        roster = rosters.find(created.id()).orElseThrow();
        give = new RequestRosterSwap(rosters, gate, check, swaps, userId -> Set.of(), RosterSwapEvents.NONE, clock)
                .request(
                        MINJI,
                        roster.id(),
                        new RequestRosterSwap.NewSwap(SwapKind.GIVE, DEC_12, "open", JUNHO, null, null, null));
        minjiShift = scheduleOf(MINJI, "open");
        seoyeonShift = scheduleOf(SEOYEON, "close");
    }

    @Test
    void theRequesterAndTheOwnerSeeTheSwapInProgressOnTheShift() {
        ShiftSwap mine = shifts.of(MINJI, List.of(minjiShift, seoyeonShift))
                .get(minjiShift)
                .swap();

        assertThat(mine.id()).isEqualTo(give.id());
        assertThat(mine.kind()).isEqualTo("GIVE");
        assertThat(mine.status()).isEqualTo("PENDING_ACCEPT");
        assertThat(mine.counterpartId()).isEqualTo(JUNHO);
        assertThat(mine.counterpartName()).isEqualTo("준호");
        assertThat(shifts.of(MINJI, List.of(seoyeonShift)).get(seoyeonShift).swap())
                .as("걸리지 않은 근무에는 없다")
                .isNull();
        assertThat(shifts.of(OWNER, List.of(minjiShift)).get(minjiShift).swap().counterpartName())
                .isEqualTo("준호");
        ShiftBadge others = shifts.of(SEOYEON, List.of(minjiShift)).get(minjiShift);
        assertThat(others.code()).isEqualTo("D");
        assertThat(others.breakMinutes()).as("근무 규칙의 휴게").isEqualTo(60);
        assertThat(others.swap()).as("그 요청에 걸리지 않은 멤버에게는 없다").isNull();
    }

    @Test
    void aBlockedCounterpartIsNotNamedExceptToTheOwner() {
        blockedWithMinji.add(JUNHO);

        ShiftSwap mine = shifts.of(MINJI, List.of(minjiShift)).get(minjiShift).swap();

        assertThat(mine.counterpartId()).isEqualTo(JUNHO);
        assertThat(mine.counterpartName()).isNull();
        assertThat(shifts.of(OWNER, List.of(minjiShift)).get(minjiShift).swap().counterpartName())
                .isEqualTo("준호");
    }

    private UUID scheduleOf(UUID userId, String shiftId) {
        int revision = rosters.find(roster.id()).orElseThrow().publishedRevision();
        return rosters.locked(roster.id(), locked -> locked.linkedCells(revision).stream()
                        .filter(linked -> linked.cell()
                                .key()
                                .equals(new CellKey(
                                        rosters.snapshot(roster.id())
                                                .flatMap(snapshot -> snapshot.memberOf(userId))
                                                .orElseThrow()
                                                .memberId(),
                                        DEC_12,
                                        shiftId)))
                        .map(LinkedCell::scheduleId)
                        .findFirst()
                        .orElseThrow())
                .orElseThrow();
    }

    private static DayChange paint(UUID userId, String shiftId) {
        return new DayChange(userId, DEC_12, List.of(new DayChange.ShiftChoice(shiftId, "barista", false)));
    }

    private static TeamDirectory directory() {
        return new TeamDirectory() {
            @Override
            public Optional<TeamMemberRole> roleOf(UUID teamId, UUID userId) {
                return Optional.empty();
            }

            @Override
            public Optional<TeamLifecycle> statusOf(UUID teamId) {
                return Optional.empty();
            }

            @Override
            public Optional<Instant> endsAtOf(UUID teamId) {
                return Optional.empty();
            }

            @Override
            public List<TeamMembership> membersOf(UUID teamId) {
                return List.of(
                        new TeamMembership(OWNER, TeamMemberRole.OWNER, Instant.EPOCH),
                        new TeamMembership(MINJI, TeamMemberRole.MEMBER, Instant.EPOCH));
            }

            @Override
            public Map<UUID, TeamCard> cardsOf(Collection<UUID> teamIds) {
                return Map.of();
            }
        };
    }
}
