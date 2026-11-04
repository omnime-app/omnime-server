package com.jaeychoi.omnime.domain.roster.manage;

import static com.jaeychoi.omnime.domain.roster.RosterFixtures.BARISTA;
import static com.jaeychoi.omnime.domain.roster.RosterFixtures.OPEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.roster.DayDemand;
import com.jaeychoi.omnime.domain.roster.LeftReason;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.RosterStateException;
import com.jaeychoi.omnime.domain.roster.ask.AskRosterMember.NewAsk;
import com.jaeychoi.omnime.domain.roster.ask.AskStatus;
import com.jaeychoi.omnime.domain.roster.ask.RosterAsk;
import com.jaeychoi.omnime.domain.roster.publish.RosterNotice;
import com.jaeychoi.omnime.domain.roster.publish.ShiftDayChange;
import com.jaeychoi.omnime.domain.roster.solve.CandidateCell;
import com.jaeychoi.omnime.domain.roster.solve.RosterCandidate;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolveRun;
import com.jaeychoi.omnime.domain.roster.solve.SlotDemand;
import com.jaeychoi.omnime.domain.roster.solve.SolveKind;
import com.jaeychoi.omnime.domain.roster.solve.SolveProblem;
import com.jaeychoi.omnime.domain.roster.solve.StartRosterSolve.Command;

/**
 * 지난날은 바뀌지 않는다(사용자 10-30 "지난날은 수정되면 안 된다"). 게시된 적이 있는 근무표에서 근무표 시간대(서울)의 오늘보다 앞선 날은 칠하기·특정
 * 날 인원·물어보기·계산·고르기·게시·멤버 빼기 어느 길로도 바뀌지 않는다. 오늘은 바꿀 수 있다. 근무표는 "오픈만" 규칙의 12월 근무표에 바리스타
 * 민지·서연, 11월 20일에 처음 게시하고 12월 10일 낮(서울)으로 시계를 옮긴다.
 */
class RosterPastDaysTest {

    private static final String SEOUL = "Asia/Seoul";
    private static final LocalDate DEC_9 = RosterWorld.DEC_1.plusDays(8);
    private static final LocalDate DEC_10 = RosterWorld.DEC_1.plusDays(9);
    private static final LocalDate DEC_12 = RosterWorld.DEC_1.plusDays(11);
    /** 서울 12월 9일 낮 12시. */
    private static final Instant DEC_9_NOON = Instant.parse("2026-12-09T03:00:00Z");
    /** 서울 12월 10일 낮 12시. */
    private static final Instant DEC_10_NOON = Instant.parse("2026-12-10T03:00:00Z");

    private final RosterWorld world = new RosterWorld();
    private final UUID minji = world.people.get(0);
    private final UUID seoyeon = world.people.get(1);
    private Roster roster;

    @BeforeEach
    void publishedInNovember() {
        Roster created = world.create.create(world.owner, world.teamId, world.lightRoster(List.of(minji, seoyeon)));
        roster = world.start.start(world.owner, created.id());
        RosterSolveRun run = world.startSolve.start(world.owner, roster.id(), full(true));
        world.drainSolves();
        world.choose.choose(
                world.owner,
                roster.id(),
                world.solveRuns.candidates(run.id()).getFirst().id(),
                false);
        publish();
    }

    @Test
    void paintingAndDayDemandRejectPastDaysButTodayStaysEditable() {
        world.clock.set(DEC_10_NOON);

        assertDayPassed(() -> world.assign.replaceDays(world.owner, roster.id(), List.of(paint(minji, DEC_9))));
        assertDayPassed(() -> world.assign.replaceDays(
                world.owner, roster.id(), List.of(paint(minji, DEC_10), paint(seoyeon, DEC_9))));
        assertThat(cellsOn(DEC_10)).as("요청은 통째로 막힌다").isEqualTo(publishedCellsOn(DEC_10));
        assertDayPassed(() -> world.dayDemand.replace(
                world.owner, roster.id(), DEC_9, List.of(new DayDemand(DEC_9, OPEN, BARISTA, 2))));

        world.assign.replaceDays(world.owner, roster.id(), List.of(paint(minji, DEC_10), paint(seoyeon, DEC_10)));
        assertThat(cellsOn(DEC_10))
                .extracting(cell -> world.accountOf(cell.memberId()))
                .containsExactlyInAnyOrder(minji, seoyeon);
        assertThat(world.dayDemand.replace(
                        world.owner, roster.id(), DEC_10, List.of(new DayDemand(DEC_10, OPEN, BARISTA, 2))))
                .hasSize(1);
    }

    @Test
    void solvingKeepsPastDaysAsTheDraftHasThemAndSolvesOnlyFromToday() {
        world.clock.set(DEC_10_NOON);
        List<RosterAssignment> pastBefore = pastCells(world.view.get(world.owner, roster.id()));
        List<SolveProblem> seen = new ArrayList<>();
        world.solver.answer = call -> {
            seen.add(call.problem());
            return null;
        };

        RosterSolveRun full = world.startSolve.start(world.owner, roster.id(), full(false));
        world.drainSolves();

        SolveProblem problem = seen.getFirst();
        assertThat(problem.start()).isEqualTo(DEC_10);
        assertThat(problem.demand()).allSatisfy(slot -> assertThat(slot.date()).isAfterOrEqualTo(DEC_10));
        assertThat(problem.demand()).extracting(SlotDemand::date).contains(DEC_10);
        assertThat(problem.neighbours().shifts()).as("지난날 칸은 고정된 근무로 이어 센다").hasSize(pastBefore.size());
        List<RosterCandidate> candidates = world.solveRuns.candidates(full.id());
        assertThat(candidates).hasSize(5);
        assertThat(candidates)
                .allSatisfy(candidate -> assertThat(pastOf(candidate.cells())).isEqualTo(asCells(pastBefore)));

        RosterSnapshot chosen =
                world.choose.choose(world.owner, roster.id(), candidates.get(1).id(), true);
        assertThat(pastCells(chosen)).containsExactlyInAnyOrderElementsOf(pastBefore);
        assertThat(chosen.assignments())
                .filteredOn(cell -> !cell.date().isBefore(DEC_10))
                .hasSize(22);

        RosterSolveRun fill = world.startSolve.start(
                world.owner, roster.id(), new Command(SolveKind.FILL, null, null, null, null, null));
        world.drainSolves();
        RosterCandidate filled = world.solveRuns.candidates(fill.id()).getFirst();
        assertThat(pastOf(filled.cells())).isEqualTo(asCells(pastBefore));
        assertThat(pastCells(world.choose.applyFill(world.owner, roster.id(), filled.id())))
                .containsExactlyInAnyOrderElementsOf(pastBefore);
    }

    @Test
    void aRosterWhosePeriodHasPassedIsNotSolved() {
        world.clock.set(Instant.parse("2027-01-02T03:00:00Z"));

        assertDayPassed(() -> world.startSolve.start(world.owner, roster.id(), full(true)));
    }

    @Test
    void anAskForADayThatHasPassedIsRejectedAndAPendingOneIsClosedOnAnswer() {
        world.clock.set(DEC_9_NOON);
        RosterAsk pending = world.ask.ask(world.owner, roster.id(), new NewAsk(minji, DEC_9, OPEN, BARISTA));

        world.clock.set(DEC_10_NOON);
        assertDayPassed(() -> world.ask.ask(world.owner, roster.id(), new NewAsk(seoyeon, DEC_9, OPEN, BARISTA)));
        List<RosterAssignment> before = cellsOn(DEC_9);
        assertThatThrownBy(() -> world.ask.accept(minji, pending.id()))
                .isInstanceOfSatisfying(RosterStateException.class, e -> assertThat(e.reason())
                        .isEqualTo(RosterStateException.Reason.ASK_CLOSED));

        assertThat(world.asks.find(pending.id()).orElseThrow().status()).isEqualTo(AskStatus.CANCELLED);
        assertThat(cellsOn(DEC_9)).isEqualTo(before);
    }

    @Test
    void republishingLeavesPastDaysOnTheCalendarAndOutOfTheChangeNotice() {
        Set<UUID> pastSchedules = scheduleIdsBefore(DEC_10);
        world.clock.set(DEC_9_NOON);
        // 그날이 오늘일 때 고친 칸 — 게시하기 전에 지난날이 된다.
        UUID dec9Worker = world.accountOf(publishedCellsOn(DEC_9).getFirst().memberId());
        UUID other = dec9Worker.equals(minji) ? seoyeon : minji;
        world.assign.replaceDays(world.owner, roster.id(), List.of(paint(other, DEC_9), clear(dec9Worker, DEC_9)));
        world.clock.set(DEC_10_NOON);
        UUID dec12Worker = world.accountOf(publishedCellsOn(DEC_12).getFirst().memberId());
        UUID dec12Other = dec12Worker.equals(minji) ? seoyeon : minji;
        world.assign.replaceDays(
                world.owner, roster.id(), List.of(paint(dec12Other, DEC_12), clear(dec12Worker, DEC_12)));
        world.announced.clear();

        publish();

        assertThat(publishedCellsOn(DEC_9))
                .extracting(cell -> world.accountOf(cell.memberId()))
                .containsExactly(dec9Worker);
        assertThat(cellsOn(DEC_9))
                .as("다듬기의 지난날도 게시된 칸으로 돌아온다")
                .extracting(cell -> world.accountOf(cell.memberId()))
                .containsExactly(dec9Worker);
        assertThat(publishedCellsOn(DEC_12))
                .extracting(cell -> world.accountOf(cell.memberId()))
                .containsExactly(dec12Other);
        assertThat(scheduleIdsBefore(DEC_10)).as("지난날의 근무 일정은 그대로").isEqualTo(pastSchedules);
        assertThat(world.calendar.removed.values())
                .allSatisfy(entry -> assertThat(entry.startAt().toLocalDate()).isAfterOrEqualTo(DEC_10));
        List<ShiftDayChange> changes = world.announced.stream()
                .flatMap(announcement -> announcement.notices().stream())
                .filter(notice -> notice.kind() == RosterNotice.Kind.CHANGED)
                .flatMap(notice -> notice.changes().stream())
                .toList();
        assertThat(changes).isNotEmpty().allSatisfy(change -> assertThat(change.date())
                .isEqualTo(DEC_12));
    }

    @Test
    void removingAMemberKeepsTheirPastCellsAndClearsOnlyFromToday() {
        world.clock.set(DEC_10_NOON);
        List<RosterAssignment> minjiPast = pastCells(world.view.get(world.owner, roster.id())).stream()
                .filter(cell -> world.isAccount(cell.memberId(), minji))
                .toList();
        assertThat(minjiPast).isNotEmpty();
        Set<UUID> pastSchedules = scheduleIdsBefore(DEC_10);

        world.members.remove(world.owner, roster.id(), minji);

        RosterSnapshot draft = world.view.get(world.owner, roster.id());
        assertThat(draft.members())
                .filteredOn(member -> member.accountId().equals(minji))
                .singleElement()
                .satisfies(member -> {
                    assertThat(member.left()).isTrue();
                    assertThat(member.leftReason()).as("모임장이 뺐다 — 이름은 그대로 보인다").isEqualTo(LeftReason.REMOVED);
                });
        assertThat(draft.assignments())
                .filteredOn(cell -> world.isAccount(cell.memberId(), minji))
                .containsExactlyInAnyOrderElementsOf(minjiPast);
        assertThat(scheduleIdsBefore(DEC_10)).isEqualTo(pastSchedules);
        world.members.remove(world.owner, roster.id(), minji);
        assertThat(world.view.get(world.owner, roster.id()).assignments())
                .as("이미 빠진 줄을 다시 빼도 지난날은 그대로")
                .filteredOn(cell -> world.isAccount(cell.memberId(), minji))
                .hasSize(minjiPast.size());

        publish();

        RosterSnapshot published = world.rosters.publishedSnapshot(roster.id()).orElseThrow();
        assertThat(published.members()).extracting(RosterMember::accountId).contains(minji);
        assertThat(published.assignments())
                .filteredOn(cell -> world.isAccount(cell.memberId(), minji))
                .extracting(RosterAssignment::date)
                .allSatisfy(date -> assertThat(date).isBefore(DEC_10))
                .hasSize(minjiPast.size());
    }

    /** 뺀 사람이 나중에 모임을 떠나면 "탈퇴한 멤버"가 된다 — 떠난 때·칸은 그대로. 다시 넣으면 빠진 표시가 모두 빠진다. */
    @Test
    void aRemovedRowBecomesTeamLeftWhenThePersonLeavesAndClearsWhenAddedBack() {
        world.clock.set(DEC_10_NOON);
        world.members.remove(world.owner, roster.id(), minji);
        RosterMember removed = rowOf(minji);
        world.clock.set(DEC_10_NOON.plusSeconds(86_400));

        world.members.departTeam(world.teamId, minji);

        assertThat(rowOf(minji)).satisfies(member -> {
            assertThat(member.leftReason()).isEqualTo(LeftReason.TEAM_LEFT);
            assertThat(member.leftAt()).isEqualTo(removed.leftAt());
        });
        assertThat(world.leftNotices).as("빈 근무는 뺄 때 이미 생겼다 — 다시 알리지 않는다").isEmpty();

        world.members.put(world.owner, roster.id(), world.barista(minji));
        assertThat(rowOf(minji)).satisfies(member -> {
            assertThat(member.left()).isFalse();
            assertThat(member.leftReason()).isNull();
        });
    }

    // ---- 돕는 것 ----

    private RosterMember rowOf(UUID userId) {
        return world.view.get(world.owner, roster.id()).members().stream()
                .filter(member -> member.accountId().equals(userId))
                .findFirst()
                .orElseThrow();
    }

    private void publish() {
        int open = world.check.warnings(world.owner, roster.id()).openWarnings();
        world.publish.publish(world.owner, roster.id(), SEOUL, open);
    }

    private List<RosterAssignment> cellsOn(LocalDate date) {
        return world.view.get(world.owner, roster.id()).assignments().stream()
                .filter(cell -> cell.date().equals(date))
                .toList();
    }

    private List<RosterAssignment> publishedCellsOn(LocalDate date) {
        return world.rosters.publishedSnapshot(roster.id()).orElseThrow().assignments().stream()
                .filter(cell -> cell.date().equals(date))
                .toList();
    }

    private Set<UUID> scheduleIdsBefore(LocalDate date) {
        return world.calendar.live.entrySet().stream()
                .filter(entry -> entry.getValue().startAt().toLocalDate().isBefore(date))
                .map(java.util.Map.Entry::getKey)
                .collect(Collectors.toSet());
    }

    private static List<RosterAssignment> pastCells(RosterSnapshot snapshot) {
        return snapshot.assignments().stream()
                .filter(cell -> cell.date().isBefore(DEC_10))
                .toList();
    }

    private static Set<CandidateCell> pastOf(List<CandidateCell> cells) {
        return cells.stream().filter(cell -> cell.date().isBefore(DEC_10)).collect(Collectors.toSet());
    }

    private static Set<CandidateCell> asCells(List<RosterAssignment> cells) {
        return cells.stream().map(CandidateCell::of).collect(Collectors.toSet());
    }

    private static void assertDayPassed(ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOfSatisfying(RosterStateException.class, e -> assertThat(e.reason())
                .isEqualTo(RosterStateException.Reason.DAY_PASSED));
    }

    private static Command full(boolean keepManual) {
        return new Command(SolveKind.FULL, keepManual, null, null, null, null);
    }

    private static DayChange paint(UUID userId, LocalDate date) {
        return new DayChange(userId, date, List.of(new DayChange.ShiftChoice(OPEN, BARISTA, false)));
    }

    private static DayChange clear(UUID userId, LocalDate date) {
        return new DayChange(userId, date, List.of());
    }
}
