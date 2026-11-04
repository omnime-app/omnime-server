package com.jaeychoi.omnime.domain.roster.manage;

import static com.jaeychoi.omnime.domain.roster.RosterFixtures.BARISTA;
import static com.jaeychoi.omnime.domain.roster.RosterFixtures.CASHIER;
import static com.jaeychoi.omnime.domain.roster.RosterFixtures.CLOSE;
import static com.jaeychoi.omnime.domain.roster.RosterFixtures.NIGHT;
import static com.jaeychoi.omnime.domain.roster.RosterFixtures.OPEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.roster.FixedRosterTeams;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.MemberJoin;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterStateException;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.check.RosterPrecheckFailedException;
import com.jaeychoi.omnime.domain.roster.publish.PublishedRoster;
import com.jaeychoi.omnime.domain.roster.publish.RosterAnnouncement;
import com.jaeychoi.omnime.domain.roster.publish.RosterNotice;
import com.jaeychoi.omnime.domain.roster.publish.RosterWarningsUnconfirmedException;
import com.jaeychoi.omnime.domain.roster.publish.ShiftDayChange;
import com.jaeychoi.omnime.domain.roster.publish.ShiftEntry;
import com.jaeychoi.omnime.domain.roster.view.MyRosterSummary;
import com.jaeychoi.omnime.domain.roster.view.RosterCard;
import com.jaeychoi.omnime.domain.roster.view.RosterCardState;
import com.jaeychoi.omnime.domain.roster.view.RosterCards;
import com.jaeychoi.omnime.domain.roster.view.TodayShifts;

/** 사전 점검으로 막기, 게시(확인·캘린더·revision 차이·알림), 게시된 근무표를 누가 보나, 모임 상세 카드. */
class RosterPublishTest {

    private static final String SEOUL = "Asia/Seoul";
    private static final LocalDate DEC_2 = RosterWorld.DEC_1.plusDays(1);
    private static final LocalDate DEC_5 = RosterWorld.DEC_1.plusDays(4);
    private static final LocalDate DEC_12 = RosterWorld.DEC_1.plusDays(11);

    private final RosterWorld world = new RosterWorld();
    private final UUID minji = world.people.get(0);
    private final UUID seoyeon = world.people.get(1);
    private final UUID outsider = world.people.get(7);

    // ---- 사전 점검 ----

    @Test
    void startingIsRefusedWhileThePrecheckFindsAShortage() {
        Roster cafe = world.create.create(
                world.owner, world.teamId, world.december(List.of(world.barista(minji)), List.of()));

        assertThatThrownBy(() -> world.start.start(world.owner, cafe.id()))
                .isInstanceOfSatisfying(RosterPrecheckFailedException.class, e -> {
                    assertThat(e.precheck().shortage()).isTrue();
                    assertThat(e.precheck().weeks()).anyMatch(week -> week.required() > week.capacity());
                });
        assertThat(world.view.get(world.owner, cafe.id()).roster().status()).isEqualTo(RosterStatus.DRAFT);

        Roster light = world.create.create(world.owner, world.teamId, world.lightRoster(List.of(minji, seoyeon)));
        assertThat(world.start.start(world.owner, light.id()).status()).isEqualTo(RosterStatus.EDITING);
    }

    // ---- 게시 ----

    @Test
    void publishingNeedsTheCurrentOpenWarningCountConfirmed() {
        Roster roster = lightEditing();
        paint(roster, minji, RosterWorld.DEC_1, OPEN);
        int open = world.check.warnings(world.owner, roster.id()).openWarnings();

        assertThat(open).isPositive();
        assertThatThrownBy(() -> world.publish.publish(world.owner, roster.id(), SEOUL, null))
                .isInstanceOfSatisfying(RosterWarningsUnconfirmedException.class, e -> assertThat(e.openWarnings())
                        .isEqualTo(open));
        assertThatThrownBy(() -> world.publish.publish(world.owner, roster.id(), SEOUL, open + 1))
                .isInstanceOfSatisfying(RosterWarningsUnconfirmedException.class, e -> assertThat(e.openWarnings())
                        .isEqualTo(open));

        PublishedRoster published = world.publish.publish(world.owner, roster.id(), SEOUL, open);

        assertThat(published.openWarnings()).isEqualTo(open);
        assertThat(published.roster().publishedRevision()).isEqualTo(1);
        assertThat(published.roster().draftRevision()).isEqualTo(2);
        assertThat(published.roster().status()).isEqualTo(RosterStatus.PUBLISHED);
    }

    @Test
    void theFirstPublishNeedsAKnownTimezoneAndOnlyTheOwnerPublishes() {
        Roster roster = lightEditing();
        int open = world.check.warnings(world.owner, roster.id()).openWarnings();

        assertThatThrownBy(() -> world.publish.publish(world.owner, roster.id(), null, open))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(InvalidRosterException.Reason.TIMEZONE_REQUIRED));
        assertThatThrownBy(() -> world.publish.publish(world.owner, roster.id(), "Mars/Base", open))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(InvalidRosterException.Reason.INVALID_TIMEZONE));
        assertThatThrownBy(() -> world.publish.publish(minji, roster.id(), SEOUL, open))
                .isInstanceOf(FixedRosterTeams.NotOwner.class);
    }

    @Test
    void aDraftThatIsNotEditingCannotBePublished() {
        Roster draft = world.create.create(world.owner, world.teamId, world.lightRoster(List.of(minji)));

        assertThatThrownBy(() -> world.publish.publish(world.owner, draft.id(), SEOUL, null))
                .isInstanceOfSatisfying(RosterStateException.class, e -> assertThat(e.reason())
                        .isEqualTo(RosterStateException.Reason.NOT_PUBLISHABLE));
    }

    @Test
    void eachPublishedCellBecomesOneShiftOnTheMembersCalendar() {
        Roster roster = world.editingRoster();
        paintAs(roster, minji, RosterWorld.DEC_1, OPEN, BARISTA);
        paintAs(roster, seoyeon, RosterWorld.DEC_1, NIGHT, BARISTA);

        publish(roster);

        assertThat(world.calendar.of(minji)).singleElement().satisfies(entry -> {
            assertThat(entry.title()).isEqualTo("오픈 · 바리스타");
            assertThat(entry.startAt()).isEqualTo(OffsetDateTime.parse("2026-12-01T07:00+09:00"));
            assertThat(entry.endAt()).isEqualTo(OffsetDateTime.parse("2026-12-01T15:00+09:00"));
            assertThat(entry.teamId()).isEqualTo(world.teamId);
            assertThat(entry.rosterId()).isEqualTo(roster.id());
        });
        assertThat(world.calendar.of(seoyeon)).singleElement().satisfies(entry -> {
            assertThat(entry.startAt()).isEqualTo(OffsetDateTime.parse("2026-12-01T22:00+09:00"));
            assertThat(entry.endAt()).isEqualTo(OffsetDateTime.parse("2026-12-02T07:00+09:00"));
        });
    }

    @Test
    void republishingAppliesOnlyTheDifferenceBetweenRevisions() {
        Roster roster = world.editingRoster();
        world.members.put(
                world.owner,
                roster.id(),
                new com.jaeychoi.omnime.domain.roster.manage.MemberInput(minji, List.of(BARISTA, CASHIER), null));
        paintAs(roster, minji, RosterWorld.DEC_1, OPEN, BARISTA);
        paintAs(roster, minji, DEC_2, OPEN, BARISTA);
        paintAs(roster, seoyeon, DEC_5, OPEN, BARISTA);
        publish(roster);
        UUID keptId = idOf(minji, RosterWorld.DEC_1);
        UUID movedId = idOf(minji, DEC_2);
        UUID droppedId = idOf(seoyeon, DEC_5);
        world.announced.clear();

        paintAs(roster, minji, RosterWorld.DEC_1, OPEN, CASHIER);
        paintAs(roster, minji, DEC_2, CLOSE, BARISTA);
        clear(roster, seoyeon, DEC_5);
        PublishedRoster again = publish(roster);

        assertThat(again.roster().publishedRevision()).isEqualTo(2);
        assertThat(again.updated()).isEqualTo(1);
        assertThat(again.created()).isEqualTo(1);
        assertThat(again.removed()).isEqualTo(2);
        assertThat(world.calendar.live.get(keptId).title()).isEqualTo("오픈 · 캐셔");
        assertThat(world.calendar.removed).containsKeys(movedId, droppedId);
        assertThat(world.calendar.of(minji))
                .extracting(ShiftEntry::title)
                .containsExactlyInAnyOrder("오픈 · 캐셔", "마감 · 바리스타");
    }

    @Test
    void notifiesEveryMemberButTheOwnerOnceOnTheFirstPublish() {
        Roster roster = lightEditing();
        world.members.put(world.owner, roster.id(), world.barista(world.owner));
        paint(roster, minji, RosterWorld.DEC_1, OPEN);
        paint(roster, minji, DEC_2, OPEN);
        paint(roster, world.owner, DEC_5, OPEN);

        publish(roster);

        RosterAnnouncement announcement = world.announced.getFirst();
        assertThat(announcement.revision()).isEqualTo(1);
        assertThat(announcement.title()).isEqualTo("12월 근무표");
        assertThat(announcement.notices())
                .extracting(RosterNotice::userId, RosterNotice::kind, RosterNotice::workDays)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple(minji, RosterNotice.Kind.PUBLISHED, 2),
                        org.assertj.core.groups.Tuple.tuple(seoyeon, RosterNotice.Kind.PUBLISHED, 0));
    }

    @Test
    void republishingNotifiesOnlyChangedNewAndRemovedMembers() {
        Roster roster = lightEditing();
        UUID haeun = world.people.get(2);
        paint(roster, minji, DEC_12, OPEN);
        paint(roster, seoyeon, DEC_5, OPEN);
        publish(roster);
        world.announced.clear();

        paint(roster, minji, DEC_12, CLOSE);
        world.members.put(world.owner, roster.id(), world.barista(haeun));
        paint(roster, haeun, DEC_2, OPEN);
        world.members.remove(world.owner, roster.id(), seoyeon);
        publish(roster);

        List<RosterNotice> all = world.announced.stream()
                .flatMap(announcement -> announcement.notices().stream())
                .toList();
        assertThat(world.announced).allMatch(announcement -> announcement.revision() == 2);
        assertThat(all)
                .filteredOn(notice -> notice.userId().equals(minji))
                .singleElement()
                .satisfies(notice -> {
                    assertThat(notice.kind()).isEqualTo(RosterNotice.Kind.CHANGED);
                    assertThat(notice.changes())
                            .containsExactly(new ShiftDayChange(DEC_12, List.of("오픈"), List.of("마감")));
                });
        assertThat(all)
                .filteredOn(notice -> notice.userId().equals(haeun))
                .singleElement()
                .satisfies(notice -> assertThat(notice.kind()).isEqualTo(RosterNotice.Kind.PUBLISHED));
        // 빼는 순간 한 번, 그 revision을 게시할 때 한 번 — 열쇠(rev 2)가 같아 알림은 한 통이다.
        assertThat(all)
                .filteredOn(notice -> notice.userId().equals(seoyeon))
                .allSatisfy(notice -> assertThat(notice.kind()).isEqualTo(RosterNotice.Kind.REMOVED));
    }

    @Test
    void aMemberRemovedAndAddedBackGetsTheirShiftsAgainAndIsTold() {
        Roster roster = lightEditing();
        paint(roster, seoyeon, DEC_5, OPEN);
        paint(roster, seoyeon, DEC_12, OPEN);
        publish(roster);
        world.members.remove(world.owner, roster.id(), seoyeon);
        assertThat(world.calendar.of(seoyeon)).isEmpty();

        world.members.put(world.owner, roster.id(), world.barista(seoyeon));
        paint(roster, seoyeon, DEC_5, OPEN);
        paint(roster, seoyeon, DEC_12, OPEN);
        world.announced.clear();
        PublishedRoster again = publish(roster);

        assertThat(world.calendar.of(seoyeon))
                .as("같은 칸이어도 지워진 일정을 잇지 않고 새로 만든다")
                .extracting(entry -> entry.startAt().toLocalDate())
                .containsExactlyInAnyOrder(DEC_5, DEC_12);
        assertThat(again.created()).isEqualTo(2);
        assertThat(again.removed()).isZero();
        assertThat(world.announced.getFirst().notices())
                .filteredOn(notice -> notice.userId().equals(seoyeon))
                .singleElement()
                .satisfies(notice -> {
                    assertThat(notice.kind()).isEqualTo(RosterNotice.Kind.PUBLISHED);
                    assertThat(notice.workDays()).isEqualTo(2);
                });
    }

    @Test
    void removedShiftsCountOnlySchedulesThisPublishDeleted() {
        Roster roster = lightEditing();
        paint(roster, seoyeon, DEC_5, OPEN);
        paint(roster, minji, DEC_12, OPEN);
        publish(roster);
        world.members.remove(world.owner, roster.id(), seoyeon);
        clear(roster, minji, DEC_12);

        PublishedRoster again = publish(roster);

        assertThat(again.removed()).as("빼는 순간 이미 지운 서연의 근무는 다시 세지 않는다").isEqualTo(1);
    }

    @Test
    void aForcedCellStillCountsAsAnOpenWarningUntilItIsWaived() {
        Roster roster = lightEditing();
        for (int day = 1; day <= 5; day++) {
            paint(roster, minji, RosterWorld.DEC_1.plusDays(day - 1), OPEN);
        }
        int before = world.check.warnings(world.owner, roster.id()).openWarnings();
        world.assign.replaceDays(
                world.owner,
                roster.id(),
                List.of(new DayChange(
                        minji,
                        RosterWorld.DEC_1.plusDays(5),
                        List.of(new DayChange.ShiftChoice(OPEN, BARISTA, true)))));

        var check = world.check.warnings(world.owner, roster.id());
        assertThat(world.view.get(world.owner, roster.id()).assignments())
                .filteredOn(cell -> cell.date().equals(RosterWorld.DEC_1.plusDays(5)))
                .singleElement()
                .satisfies(cell -> {
                    assertThat(cell.forced()).isTrue();
                    assertThat(cell.waived()).isFalse();
                });
        assertThat(check.violations())
                .filteredOn(violation ->
                        violation.kind() == com.jaeychoi.omnime.domain.roster.check.ViolationKind.MAX_CONSECUTIVE_DAYS)
                .singleElement()
                .satisfies(violation -> assertThat(violation.waived()).isFalse());
        int forced = check.openWarnings();
        assertThatThrownBy(() -> world.publish.publish(world.owner, roster.id(), SEOUL, before))
                .isInstanceOf(RosterWarningsUnconfirmedException.class);

        world.assign.waive(
                world.owner,
                roster.id(),
                List.of(new AssignRosterShifts.CellRef(minji, RosterWorld.DEC_1.plusDays(5), OPEN)),
                true);

        var waived = world.check.warnings(world.owner, roster.id());
        assertThat(waived.openWarnings()).isLessThan(forced);
        assertThat(waived.violations())
                .as("이번만 허용한 칸이 든 어김(연속·한 주 최대)은 허용됨이다")
                .filteredOn(violation ->
                        violation.cells().stream().anyMatch(cell -> cell.date().equals(RosterWorld.DEC_1.plusDays(5))))
                .isNotEmpty()
                .allSatisfy(violation -> assertThat(violation.waived()).isTrue());
    }

    @Test
    void theRostersPlaceNotesAndRemindersGoOnItsShifts() {
        Roster roster = lightEditing();
        world.update.update(world.owner, roster.id(), new UpdateRoster.Changes(null, "성수점", "앞치마 챙기기", List.of(60)));
        paint(roster, minji, DEC_12, OPEN);
        publish(roster);
        UUID shift = idOf(minji, DEC_12);
        assertThat(world.calendar.live.get(shift)).satisfies(entry -> {
            assertThat(entry.location()).isEqualTo("성수점");
            assertThat(entry.notes()).isEqualTo("앞치마 챙기기");
            assertThat(entry.reminderMinutesBefore()).containsExactly(60);
        });
        world.calendar.changeOwnReminders(shift, List.of(10));

        world.update.update(world.owner, roster.id(), new UpdateRoster.Changes("12월 근무표(수정)", "강남점", null, null));
        publish(roster);
        assertThat(world.calendar.live.get(shift)).satisfies(entry -> {
            assertThat(entry.location()).isEqualTo("강남점");
            assertThat(entry.reminderMinutesBefore())
                    .as("근무표의 미리 알림이 그대로면 멤버가 바꾼 알림을 지킨다")
                    .containsExactly(10);
        });

        world.update.update(world.owner, roster.id(), new UpdateRoster.Changes(null, null, null, List.of(30)));
        publish(roster);
        assertThat(world.calendar.live.get(shift).reminderMinutesBefore()).containsExactly(30);
        assertThatThrownBy(() -> world.update.update(
                        world.owner, roster.id(), new UpdateRoster.Changes(null, "가".repeat(101), null, null)))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(InvalidRosterException.Reason.LOCATION_TOO_LONG));
        assertThatThrownBy(() -> world.update.update(
                        world.owner, roster.id(), new UpdateRoster.Changes(null, null, "가".repeat(501), null)))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(InvalidRosterException.Reason.NOTES_TOO_LONG));
        assertThatThrownBy(() -> world.update.update(
                        world.owner, roster.id(), new UpdateRoster.Changes(null, null, null, List.of(-2000))))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(InvalidRosterException.Reason.INVALID_REMINDER));
        assertThatThrownBy(() ->
                        world.update.update(minji, roster.id(), new UpdateRoster.Changes("남의 근무표", null, null, null)))
                .isInstanceOf(FixedRosterTeams.NotOwner.class);
    }

    @Test
    void removingAMemberAfterPublishDropsTheirUpcomingShiftsAtOnce() {
        Roster roster = lightEditing();
        paint(roster, seoyeon, DEC_5, OPEN);
        publish(roster);
        assertThat(world.calendar.of(seoyeon)).hasSize(1);

        world.members.remove(world.owner, roster.id(), seoyeon);

        assertThat(world.calendar.of(seoyeon)).isEmpty();
        assertThat(world.announced.getLast().notices()).singleElement().satisfies(notice -> assertThat(notice.kind())
                .isEqualTo(RosterNotice.Kind.REMOVED));
        assertThat(world.announced.getLast().revision()).isEqualTo(2);
    }

    /**
     * 근무표에서 빠진 멤버의 이미 시작한 근무는 남는다(빠진 칸이 일정을 가리킨다). 그 멤버가 돌아와 같은 날 같은 근무로 다시 게시되면 새 일정을 만들지
     * 않고 남은 일정을 다시 잇는다 — 같은 날 같은 시간대 근무는 사람마다 하나다.
     */
    @Test
    void aMemberBackOnTheirStartedShiftGetsTheKeptShiftBackInsteadOfASecondOne() {
        Roster roster = lightEditing();
        paint(roster, seoyeon, DEC_5, OPEN);
        publish(roster);
        UUID kept = idOf(seoyeon, DEC_5);
        // 12월 5일 10시(서울) — 오픈(7시)은 시작했고 그날은 아직 고칠 수 있다.
        world.clock.set(java.time.Instant.parse("2026-12-05T01:00:00Z"));

        world.members.remove(world.owner, roster.id(), seoyeon);
        publish(roster);
        assertThat(world.calendar.live).as("이미 시작한 근무는 남는다").containsKey(kept);

        world.members.put(world.owner, roster.id(), world.barista(seoyeon));
        paint(roster, seoyeon, DEC_5, OPEN);
        PublishedRoster again = publish(roster);

        assertThat(again.created()).isZero();
        assertThat(world.calendar.of(seoyeon)).hasSize(1);
        assertThat(idOf(seoyeon, DEC_5)).isEqualTo(kept);
        assertThat(world.published.table(world.owner, roster.id()).snapshot().assignments())
                .filteredOn(cell -> world.isAccount(cell.memberId(), seoyeon))
                .extracting(cell -> cell.date())
                .containsExactly(DEC_5);
    }

    @Test
    void leavingTheTeamLeavesALeftRowWithItsPastAndEmptiesTheFuture() {
        Roster published = lightEditing();
        paint(published, seoyeon, DEC_5, OPEN);
        paint(published, seoyeon, DEC_12, OPEN);
        publish(published);
        Roster draft = world.create.create(world.owner, world.teamId, world.lightRoster(List.of(minji, seoyeon)));
        world.announced.clear();
        // 12월 8일(근무하는 곳)에 떠난다 — 5일은 지난 칸, 12일은 앞으로 칸이다.
        world.clock.set(java.time.Instant.parse("2026-12-08T03:00:00Z"));

        assertThat(world.members.departTeam(world.teamId, seoyeon)).isEqualTo(2);

        assertThat(world.calendar.of(seoyeon))
                .as("앞으로 근무만 지운다 — 지난 근무는 모임 일정 정리가 맡는다")
                .extracting(entry -> entry.startAt().toLocalDate())
                .containsExactly(DEC_5);
        for (Roster roster : List.of(published, draft)) {
            assertThat(world.view.get(world.owner, roster.id()).members())
                    .filteredOn(member -> member.accountId().equals(seoyeon))
                    .singleElement()
                    .satisfies(member -> assertThat(member.left()).isTrue());
        }
        assertThat(world.view.get(world.owner, published.id()).assignments())
                .filteredOn(cell -> world.isAccount(cell.memberId(), seoyeon))
                .extracting(cell -> cell.date())
                .containsExactly(DEC_5);
        assertThat(world.check.warnings(world.owner, published.id()).shortages())
                .as("비워진 앞으로 칸은 부족으로 보인다")
                .anyMatch(shortage -> shortage.date().equals(DEC_12));
        assertThat(world.published.table(world.owner, published.id()).snapshot().assignments())
                .filteredOn(cell -> world.isAccount(cell.memberId(), seoyeon))
                .extracting(cell -> cell.date())
                .containsExactly(DEC_5);
        assertThat(world.leftNotices).singleElement().satisfies(left -> {
            assertThat(left.rosterId()).isEqualTo(published.id());
            assertThat(left.userId()).isEqualTo(seoyeon);
            assertThat(left.emptiedShifts()).isEqualTo(1);
        });
        assertThat(world.announced).as("떠난 사람에게는 알리지 않는다").isEmpty();
        assertThat(world.members.departTeam(world.teamId, seoyeon)).isZero();
        assertThatThrownBy(() -> paint(published, seoyeon, DEC_12.plusDays(1), OPEN))
                .isInstanceOf(InvalidRosterException.class);

        world.members.put(world.owner, published.id(), world.barista(seoyeon));
        assertThat(world.view.get(world.owner, published.id()).members())
                .filteredOn(member -> member.accountId().equals(seoyeon))
                .singleElement()
                .satisfies(member -> assertThat(member.left()).isFalse());
    }

    @Test
    void aMemberWhoLeftTheTeamGetsNoShiftAndNoNotice() {
        Roster roster = lightEditing();
        paint(roster, seoyeon, DEC_5, OPEN);
        world.calendar.leftTeam.add(seoyeon);
        world.teams.leave(world.teamId, seoyeon);

        PublishedRoster published = publish(roster);

        assertThat(published.created()).isZero();
        assertThat(world.announced.getFirst().notices())
                .noneMatch(notice -> notice.userId().equals(seoyeon));
    }

    @Test
    void deletingAPublishedRosterRemovesItsShifts() {
        Roster roster = lightEditing();
        paint(roster, minji, RosterWorld.DEC_1, OPEN);
        publish(roster);

        world.delete.delete(world.owner, roster.id());

        assertThat(world.calendar.live).isEmpty();
        assertThat(world.calendar.removed).hasSize(1);
    }

    @Test
    void editingAfterPublishWritesTheNextRevisionSeededFromThePublishedOne() {
        Roster roster = lightEditing();
        paint(roster, minji, RosterWorld.DEC_1, OPEN);
        publish(roster);

        assertThat(world.view.get(world.owner, roster.id()).assignments())
                .singleElement()
                .satisfies(cell -> assertThat(cell.date()).isEqualTo(RosterWorld.DEC_1));
        paint(roster, minji, DEC_2, OPEN);
        assertThat(world.published.table(world.owner, roster.id()).snapshot().assignments())
                .hasSize(1);
        assertThat(world.view.get(world.owner, roster.id()).assignments()).hasSize(2);
    }

    // ---- 누가 보나 ----

    @Test
    void onlyTheOwnerAndTheRostersOwnMembersReadThePublishedRoster() {
        Roster roster = lightEditing();
        paint(roster, minji, RosterWorld.DEC_1, OPEN);

        assertThatThrownBy(() -> world.published.table(minji, roster.id())).isInstanceOf(RosterNotFoundException.class);
        assertThatThrownBy(() -> world.published.table(world.owner, roster.id()))
                .isInstanceOfSatisfying(RosterStateException.class, e -> assertThat(e.reason())
                        .isEqualTo(RosterStateException.Reason.NOT_PUBLISHED));
        publish(roster);

        assertThat(world.published.table(minji, roster.id()).snapshot().assignments())
                .hasSize(1);
        assertThat(world.published.table(world.owner, roster.id()).snapshot().assignments())
                .hasSize(1);
        assertThatThrownBy(() -> world.published.table(outsider, roster.id()))
                .isInstanceOf(RosterNotFoundException.class);
        assertThatThrownBy(() -> world.published.day(outsider, roster.id(), RosterWorld.DEC_1))
                .isInstanceOf(RosterNotFoundException.class);
        assertThatThrownBy(() -> world.published.mine(outsider, roster.id()))
                .isInstanceOf(RosterNotFoundException.class);
        assertThatThrownBy(() -> world.published.table(UUID.randomUUID(), roster.id()))
                .isInstanceOf(FixedRosterTeams.NotMember.class);
        assertThatThrownBy(() -> world.view.get(minji, roster.id())).isInstanceOf(FixedRosterTeams.NotOwner.class);

        world.members.remove(world.owner, roster.id(), minji);

        assertThatThrownBy(() -> world.published.table(minji, roster.id())).isInstanceOf(RosterNotFoundException.class);
        assertThat(world.cards.of(minji, world.teamId).cards()).isEmpty();
    }

    @Test
    void summarizesMyShiftsAgainstTheTeam() {
        Roster roster = world.editingRoster();
        paintAs(roster, minji, DEC_5, OPEN, BARISTA);
        paintAs(roster, minji, RosterWorld.DEC_1.plusDays(5), NIGHT, BARISTA);
        paintAs(roster, minji, DEC_2, OPEN, BARISTA);
        publish(roster);

        MyRosterSummary mine = world.published.mine(minji, roster.id());

        assertThat(mine.workDays()).isEqualTo(3);
        assertThat(mine.workedMinutes()).isEqualTo(3 * 8 * 60 + 60 - 3 * 60);
        assertThat(mine.weekendDays()).isEqualTo(2);
        assertThat(mine.teamAverageWeekendDays()).isEqualTo(1.0);
        assertThat(mine.nightShifts()).isEqualTo(1);
        assertThatThrownBy(() -> world.published.mine(world.owner, roster.id()))
                .isInstanceOf(RosterNotFoundException.class);
    }

    @Test
    void todayListsWhoWorksEachShift() {
        Roster roster = lightEditing();
        paint(roster, minji, RosterWorld.DEC_1, OPEN);
        paint(roster, seoyeon, RosterWorld.DEC_1, CLOSE);
        publish(roster);

        TodayShifts today =
                world.published.day(seoyeon, roster.id(), RosterWorld.DEC_1).today();

        assertThat(today.shifts())
                .extracting(shift -> shift.shift().id(), TodayShifts.Shift::headcount)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(OPEN, 1), org.assertj.core.groups.Tuple.tuple(CLOSE, 1));
    }

    // ---- 모임 상세 카드 ----

    @Test
    void cardsFollowTheViewerAndTheState() {
        Roster preparing = lightEditing();
        paint(preparing, minji, RosterWorld.DEC_1, OPEN);

        RosterCard ownerDraft =
                world.cards.of(world.owner, world.teamId).cards().getFirst();
        assertThat(ownerDraft.state()).isEqualTo(RosterCardState.EDITING);
        assertThat(ownerDraft.openWarnings()).isPositive();
        assertThat(world.cards.of(minji, world.teamId).cards())
                .as("직접 배정은 게시 전에 근무할 멤버에게도 보이지 않는다")
                .isEmpty();
        assertThat(world.cards.of(outsider, world.teamId).cards()).isEmpty();

        publish(preparing);

        RosterCard ownerPublished =
                world.cards.of(world.owner, world.teamId).cards().getFirst();
        assertThat(ownerPublished.state()).isEqualTo(RosterCardState.PUBLISHED);
        assertThat(ownerPublished.myNext()).isNull();
        RosterCard memberPublished = world.cards.of(minji, world.teamId).cards().getFirst();
        assertThat(memberPublished.myNext()).satisfies(next -> {
            assertThat(next.cell().date()).isEqualTo(RosterWorld.DEC_1);
            assertThat(next.ongoing()).isFalse();
        });
        assertThat(memberPublished.myWorkDays()).isEqualTo(1);
        assertThat(memberPublished.myWeekendDays()).isZero();
        assertThat(world.cards.of(outsider, world.teamId).cards()).isEmpty();
    }

    @Test
    void aRequestsRosterShowsItsDeadlineThenOnlyPreparingToItsMembers() {
        Roster requests = world.create.create(
                world.owner,
                world.teamId,
                world.requestsRoster(
                        world.light.id(), 14, RosterWorld.NOW.plusSeconds(86_400), List.of(world.barista(minji))));
        assertThat(world.cards.of(minji, world.teamId).cards())
                .as("만드는 중은 보이지 않는다")
                .isEmpty();
        world.seedStatus(requests, RosterStatus.REQUESTING);

        RosterCard open = world.cards.of(minji, world.teamId).cards().getFirst();
        assertThat(open.state()).isEqualTo(RosterCardState.REQUESTING);
        assertThat(open.requestDeadline()).isEqualTo(RosterWorld.NOW.plusSeconds(86_400));
        assertThat(open.openWarnings()).isNull();

        world.clock.set(RosterWorld.NOW.plusSeconds(2 * 86_400));
        RosterCard closed = world.cards.of(minji, world.teamId).cards().getFirst();
        assertThat(closed.state()).isEqualTo(RosterCardState.PREPARING);
        assertThat(closed.requestDeadline()).isNull();
        world.seedStatus(requests, RosterStatus.EDITING);
        assertThat(world.cards.of(minji, world.teamId).cards().getFirst().state())
                .isEqualTo(RosterCardState.PREPARING);
        assertThat(world.cards.of(outsider, world.teamId).cards()).isEmpty();
    }

    @Test
    void endedPublishedRostersAreOnlyCounted() {
        Roster november = world.create.create(
                world.owner,
                world.teamId,
                new com.jaeychoi.omnime.domain.roster.manage.NewRoster(
                        "11월 근무표",
                        LocalDate.of(2026, 11, 1),
                        LocalDate.of(2026, 11, 14),
                        com.jaeychoi.omnime.domain.roster.RosterMode.DIRECT,
                        world.light.id(),
                        null,
                        List.of(world.barista(minji), world.barista(seoyeon)),
                        List.of()));
        world.start.start(world.owner, november.id());
        publish(november);

        RosterCards cards = world.cards.of(minji, world.teamId);

        assertThat(cards.cards()).isEmpty();
        assertThat(cards.pastCount()).isEqualTo(1);
        assertThat(world.cards.of(outsider, world.teamId).pastCount()).isZero();
    }

    @Test
    void aMemberAddedAfterPublishIsMarkedAddedLater() {
        Roster roster = lightEditing();
        publish(roster);

        assertThat(world.members
                        .put(world.owner, roster.id(), world.barista(world.people.get(3)))
                        .joined())
                .isEqualTo(MemberJoin.ADDED_LATER);
    }

    // ---- 돕는 것 ----

    private Roster lightEditing() {
        Roster roster = world.create.create(world.owner, world.teamId, world.lightRoster(List.of(minji, seoyeon)));
        return world.start.start(world.owner, roster.id());
    }

    private PublishedRoster publish(Roster roster) {
        int open = world.check.warnings(world.owner, roster.id()).openWarnings();
        return world.publish.publish(world.owner, roster.id(), SEOUL, open);
    }

    private void paint(Roster roster, UUID userId, LocalDate date, String shiftId) {
        paintAs(roster, userId, date, shiftId, BARISTA);
    }

    private void paintAs(Roster roster, UUID userId, LocalDate date, String shiftId, String positionId) {
        world.assign.replaceDays(
                world.owner,
                roster.id(),
                List.of(new DayChange(userId, date, List.of(new DayChange.ShiftChoice(shiftId, positionId, false)))));
    }

    private void clear(Roster roster, UUID userId, LocalDate date) {
        world.assign.replaceDays(world.owner, roster.id(), List.of(new DayChange(userId, date, List.of())));
    }

    private UUID idOf(UUID userId, LocalDate date) {
        return world.calendar.live.entrySet().stream()
                .filter(entry -> entry.getValue().userId().equals(userId)
                        && entry.getValue().startAt().toLocalDate().equals(date))
                .map(java.util.Map.Entry::getKey)
                .findFirst()
                .orElseThrow();
    }
}
