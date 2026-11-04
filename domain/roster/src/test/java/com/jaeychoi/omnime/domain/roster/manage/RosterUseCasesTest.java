package com.jaeychoi.omnime.domain.roster.manage;

import static com.jaeychoi.omnime.domain.roster.RosterFixtures.BARISTA;
import static com.jaeychoi.omnime.domain.roster.RosterFixtures.CASHIER;
import static com.jaeychoi.omnime.domain.roster.RosterFixtures.OPEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.roster.AssignmentOrigin;
import com.jaeychoi.omnime.domain.roster.DayDemand;
import com.jaeychoi.omnime.domain.roster.FixedRosterTeams;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException.Reason;
import com.jaeychoi.omnime.domain.roster.MemberJoin;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterFixtures;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.RosterStateException;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.check.RosterCheck;
import com.jaeychoi.omnime.domain.roster.check.ViolationKind;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplate;

/** 근무표 만들기 → 다듬기 → 직접 배정. 상한(S7)·상태·모임장만을 고정한다. */
class RosterUseCasesTest {

    private final RosterWorld world = new RosterWorld();

    @Test
    void createsADraftThatCopiesTheTemplatesRules() {
        Roster roster = world.create.create(
                world.owner, world.teamId, world.december(List.of(world.barista(world.people.get(0))), List.of()));
        world.templates.update(
                world.template.edited("카페 기본", RosterFixtures.cafe(List.of(), List.of()), RosterWorld.NOW));

        RosterSnapshot snapshot = world.view.get(world.owner, roster.id());

        assertThat(snapshot.roster().status()).isEqualTo(RosterStatus.DRAFT);
        assertThat(snapshot.roster().publishedRevision()).isZero();
        assertThat(snapshot.roster().templateId()).isEqualTo(world.template.id());
        assertThat(snapshot.roster().rules()).as("틀을 고쳐도 근무표는 그대로").isEqualTo(RosterFixtures.cafe());
        assertThat(snapshot.members()).singleElement().satisfies(member -> assertThat(member.joined())
                .isEqualTo(MemberJoin.START));
    }

    /** Omni의 근무표 확인 카드가 쓰는 미리 보기 — 만들기와 같은 검사를 지나되 저장하지 않고, 그 근무표로 사전 점검을 센다. */
    @Test
    void previewChecksLikeCreateButSavesNothing() {
        NewRoster input = world.december(List.of(world.barista(world.people.get(0))), List.of());

        RosterSnapshot preview = world.create.preview(world.owner, world.teamId, input);

        assertThat(preview.members()).hasSize(1);
        assertThat(world.rosters.listByTeam(world.teamId)).isEmpty();
        assertThat(world.check.precheckOf(preview).weeks())
                .as("저장하지 않은 근무표로도 센다")
                .isNotEmpty();
        assertThatThrownBy(() -> world.create.preview(world.people.get(0), world.teamId, input))
                .as("모임장만")
                .isNotInstanceOf(InvalidRosterException.class);
        assertThatThrownBy(() -> world.create.preview(
                        world.owner,
                        world.teamId,
                        world.december(List.of(world.barista(UUID.randomUUID())), List.of())))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.NOT_TEAM_MEMBER));
    }

    @Test
    void refusesMoreThanTwentyMembers() {
        List<MemberInput> twentyOne =
                world.people.subList(0, 21).stream().map(world::barista).toList();

        assertThatThrownBy(() -> world.create.create(world.owner, world.teamId, world.december(twentyOne, List.of())))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.MEMBER_LIMIT));
        assertThat(world.create.create(world.owner, world.teamId, world.december(twentyOne.subList(0, 20), List.of())))
                .isNotNull();
    }

    @Test
    void refusesMembersTimesDaysOverTheLimit() {
        CreateRoster tight = new CreateRoster(
                world.rosters,
                world.templates,
                world.teams,
                new com.jaeychoi.omnime.domain.roster.RosterLimits(20, 100, 62),
                userId -> 500,
                world.clock);
        List<MemberInput> four =
                world.people.subList(0, 4).stream().map(world::barista).toList();

        assertThatThrownBy(() -> tight.create(world.owner, world.teamId, world.december(four, List.of())))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.MEMBER_DAYS_LIMIT));
    }

    @Test
    void refusesAPeriodLongerThanSixtyTwoDays() {
        NewRoster tooLong = new NewRoster(
                "긴 근무표",
                RosterWorld.DEC_1,
                RosterWorld.DEC_1.plusDays(62),
                RosterMode.DIRECT,
                world.template.id(),
                null,
                List.of(),
                List.of());

        assertThatThrownBy(() -> world.create.create(world.owner, world.teamId, tooLong))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.PERIOD_TOO_LONG));
    }

    @Test
    void refusesSomeoneOutsideTheTeamAndUnknownPositions() {
        MemberInput stranger = world.barista(UUID.randomUUID());
        MemberInput cook = new MemberInput(world.people.get(0), List.of("cook"), null);

        assertThatThrownBy(() ->
                        world.create.create(world.owner, world.teamId, world.december(List.of(stranger), List.of())))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.NOT_TEAM_MEMBER));
        assertThatThrownBy(
                        () -> world.create.create(world.owner, world.teamId, world.december(List.of(cook), List.of())))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.UNKNOWN_POSITION));
    }

    @Test
    void onlyTheOwnerCreatesAndReads() {
        UUID member = world.people.get(0);

        assertThatThrownBy(() -> world.create.create(member, world.teamId, world.december(List.of(), List.of())))
                .isInstanceOf(FixedRosterTeams.NotOwner.class);
        Roster roster = world.editingRoster();
        assertThatThrownBy(() -> world.view.get(member, roster.id())).isInstanceOf(FixedRosterTeams.NotOwner.class);
    }

    @Test
    void writesCellsToTheDraftRevisionAsManual() {
        Roster roster = world.editingRoster();
        UUID minji = world.people.get(0);

        RosterCheck check = world.assign.replaceDays(
                world.owner,
                roster.id(),
                List.of(new DayChange(
                        minji, RosterWorld.DEC_1, List.of(new DayChange.ShiftChoice(OPEN, BARISTA, false)))));

        RosterSnapshot snapshot = world.view.get(world.owner, roster.id());
        assertThat(roster.draftRevision()).isEqualTo(1);
        assertThat(snapshot.assignments())
                .containsExactly(new RosterAssignment(
                        world.member(roster.id(), minji),
                        RosterWorld.DEC_1,
                        OPEN,
                        BARISTA,
                        AssignmentOrigin.MANUAL,
                        false));
        assertThat(check.shortages())
                .noneMatch(shortage -> shortage.date().equals(RosterWorld.DEC_1)
                        && shortage.shiftId().equals(OPEN)
                        && BARISTA.equals(shortage.positionId()));
    }

    @Test
    void repaintingADayReplacesItAndAnEmptyDayClearsIt() {
        Roster roster = world.editingRoster();
        UUID minji = world.people.get(0);
        paint(roster, minji, RosterWorld.DEC_1, OPEN);

        paint(roster, minji, RosterWorld.DEC_1, RosterFixtures.CLOSE);
        assertThat(world.view.get(world.owner, roster.id()).assignments())
                .extracting(RosterAssignment::shiftId)
                .containsExactly(RosterFixtures.CLOSE);

        world.assign.replaceDays(world.owner, roster.id(), List.of(new DayChange(minji, RosterWorld.DEC_1, List.of())));
        assertThat(world.view.get(world.owner, roster.id()).assignments()).isEmpty();
    }

    @Test
    void refusesAPositionTheMemberCannotWork() {
        Roster roster = world.editingRoster();

        assertThatThrownBy(() -> world.assign.replaceDays(
                        world.owner,
                        roster.id(),
                        List.of(new DayChange(
                                world.people.get(0),
                                RosterWorld.DEC_1,
                                List.of(new DayChange.ShiftChoice(OPEN, CASHIER, false))))))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.POSITION_NOT_ALLOWED));
    }

    @Test
    void refusesCellsBeforeEditingStartsAndForNonMembersOrOutsideThePeriod() {
        Roster draft = world.create.create(
                world.owner, world.teamId, world.december(List.of(world.barista(world.people.get(0))), List.of()));
        DayChange change = new DayChange(
                world.people.get(0), RosterWorld.DEC_1, List.of(new DayChange.ShiftChoice(OPEN, BARISTA, false)));

        assertThatThrownBy(() -> world.assign.replaceDays(world.owner, draft.id(), List.of(change)))
                .isInstanceOfSatisfying(RosterStateException.class, e -> assertThat(e.reason())
                        .isEqualTo(RosterStateException.Reason.NOT_EDITING));

        Roster editing = world.seedEditing(draft);
        DayChange outsider = new DayChange(
                world.people.get(5), RosterWorld.DEC_1, List.of(new DayChange.ShiftChoice(OPEN, BARISTA, false)));
        DayChange january = new DayChange(
                world.people.get(0),
                LocalDate.of(2027, 1, 1),
                List.of(new DayChange.ShiftChoice(OPEN, BARISTA, false)));
        assertThatThrownBy(() -> world.assign.replaceDays(world.owner, editing.id(), List.of(outsider)))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.NOT_ROSTER_MEMBER));
        assertThatThrownBy(() -> world.assign.replaceDays(world.owner, editing.id(), List.of(january)))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.DATE_OUTSIDE_PERIOD));
    }

    @Test
    void startingIsOnlyForDirectRostersAndRepeatsSafely() {
        Roster requests = world.create.create(
                world.owner,
                world.teamId,
                world.requestsRoster(world.template.id(), 14, RosterWorld.NOW.plusSeconds(86_400), List.of()));
        Roster direct = world.editingRoster();

        assertThatThrownBy(() -> world.start.start(world.owner, requests.id()))
                .isInstanceOfSatisfying(RosterStateException.class, e -> assertThat(e.reason())
                        .isEqualTo(RosterStateException.Reason.REQUESTS_NOT_AVAILABLE));
        assertThat(world.start.start(world.owner, direct.id()).status()).isEqualTo(RosterStatus.EDITING);
    }

    @Test
    void waivingMarksTheViolationAsWaived() {
        Roster roster = world.editingRoster();
        UUID minji = world.people.get(0);
        for (int day = 0; day < 6; day++) {
            paint(roster, minji, RosterWorld.DEC_1.plusDays(day), OPEN);
        }

        RosterCheck check = world.assign.waive(
                world.owner,
                roster.id(),
                List.of(new AssignRosterShifts.CellRef(minji, RosterWorld.DEC_1.plusDays(5), OPEN)),
                true);

        assertThat(check.violations())
                .filteredOn(violation -> violation.kind() == ViolationKind.MAX_CONSECUTIVE_DAYS)
                .singleElement()
                .satisfies(violation -> assertThat(violation.waived()).isTrue());
    }

    @Test
    void addingAMemberWhileEditingMarksThemAddedLaterAndRemovingClearsTheirCells() {
        Roster roster = world.editingRoster();
        UUID minji = world.people.get(0);
        paint(roster, minji, RosterWorld.DEC_1, OPEN);

        world.members.put(world.owner, roster.id(), world.barista(world.people.get(9)));
        world.members.remove(world.owner, roster.id(), minji);

        RosterSnapshot snapshot = world.view.get(world.owner, roster.id());
        assertThat(snapshot.members())
                .extracting(member -> member.accountId(), member -> member.joined())
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple(world.people.get(1), MemberJoin.START),
                        org.assertj.core.groups.Tuple.tuple(world.people.get(9), MemberJoin.ADDED_LATER));
        assertThat(snapshot.assignments()).isEmpty();
    }

    @Test
    void addingTheTwentyFirstMemberIsRefusedButEditingAnExistingOneIsNot() {
        Roster roster = world.create.create(
                world.owner,
                world.teamId,
                world.december(
                        world.people.subList(0, 20).stream().map(world::barista).toList(), List.of()));

        assertThatThrownBy(() -> world.members.put(world.owner, roster.id(), world.barista(world.people.get(20))))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.MEMBER_LIMIT));
        assertThat(world.members
                        .put(
                                world.owner,
                                roster.id(),
                                new MemberInput(world.people.get(0), List.of(BARISTA, CASHIER), 3))
                        .weeklyMaxDays())
                .isEqualTo(3);
    }

    @Test
    void replacesOneDaysDemandAndChecksIt() {
        Roster roster = world.editingRoster();

        world.dayDemand.replace(
                world.owner,
                roster.id(),
                RosterWorld.DEC_1,
                List.of(new DayDemand(RosterWorld.DEC_1, OPEN, BARISTA, 0)));

        assertThat(world.view.get(world.owner, roster.id()).dayDemands()).hasSize(1);
        assertThat(world.check.warnings(world.owner, roster.id()).shortages())
                .noneMatch(shortage -> shortage.date().equals(RosterWorld.DEC_1)
                        && shortage.shiftId().equals(OPEN)
                        && BARISTA.equals(shortage.positionId()));
        assertThatThrownBy(() -> world.dayDemand.replace(
                        world.owner,
                        roster.id(),
                        RosterWorld.DEC_1,
                        List.of(new DayDemand(RosterWorld.DEC_1, OPEN, BARISTA, 100))))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.INVALID_COUNT));
    }

    @Test
    void deletingHidesTheRoster() {
        Roster roster = world.editingRoster();

        world.delete.delete(world.owner, roster.id());

        assertThat(world.view.list(world.owner, world.teamId)).isEmpty();
        assertThatThrownBy(() -> world.view.get(world.owner, roster.id())).isInstanceOf(RosterNotFoundException.class);
    }

    @Test
    void refusesARequestDeadlineOnADirectRoster() {
        NewRoster direct = new NewRoster(
                "12월",
                RosterWorld.DEC_1,
                RosterWorld.DEC_1.plusDays(6),
                RosterMode.DIRECT,
                world.template.id(),
                RosterWorld.NOW,
                List.of(),
                List.of());

        assertThatThrownBy(() -> world.create.create(world.owner, world.teamId, direct))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.REQUEST_DEADLINE_NOT_ALLOWED));
    }

    @Test
    void refusesATemplateFromAnotherTeam() {
        UUID otherTeam = UUID.randomUUID();
        RosterTemplate foreign =
                RosterTemplate.create(otherTeam, world.owner, "남의 것", RosterFixtures.cafe(), RosterWorld.NOW);
        world.templates.insert(foreign);
        NewRoster input = new NewRoster(
                "12월",
                RosterWorld.DEC_1,
                RosterWorld.DEC_1,
                RosterMode.DIRECT,
                foreign.id(),
                null,
                List.of(),
                List.of());

        assertThatThrownBy(() -> world.create.create(world.owner, world.teamId, input))
                .isInstanceOf(com.jaeychoi.omnime.domain.roster.template.RosterTemplateNotFoundException.class);
    }

    private void paint(Roster roster, UUID userId, LocalDate date, String shiftId) {
        world.assign.replaceDays(
                world.owner,
                roster.id(),
                List.of(new DayChange(userId, date, List.of(new DayChange.ShiftChoice(shiftId, BARISTA, false)))));
    }
}
