package com.jaeychoi.omnime.domain.roster.manage;

import static com.jaeychoi.omnime.domain.roster.RosterFixtures.BARISTA;
import static com.jaeychoi.omnime.domain.roster.RosterFixtures.OPEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.roster.FixedRosterTeams;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException.Reason;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.RosterStateException;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.check.ViolationKind;
import com.jaeychoi.omnime.domain.roster.publish.RosterGuestConverted;
import com.jaeychoi.omnime.domain.roster.publish.ShiftEntry;
import com.jaeychoi.omnime.domain.roster.rules.Pair;
import com.jaeychoi.omnime.domain.roster.rules.PairKind;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.domain.roster.solve.SolveKind;
import com.jaeychoi.omnime.domain.roster.solve.StartRosterSolve.Command;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplate;

/**
 * 임시 멤버를 회원으로 전환한다(임시 멤버 서버 3) — 근무 멤버 번호는 그대로 곁 표 줄만 바뀌고, 게시된 근무표면 오늘 이후 칸만 캘린더 일정과
 * 알림 한 번, 지난 칸은 기록만. 대상 회원의 앞뒤 근무표를 이어 센 어김은 확인한 수와 같아야 하고 그 칸에 "조건 어김" 표시가 남는다.
 */
class RosterGuestConvertTest {

    private static final String SEOUL = "Asia/Seoul";
    private static final LocalDate DEC_2 = RosterWorld.DEC_1.plusDays(1);
    private static final LocalDate DEC_5 = RosterWorld.DEC_1.plusDays(4);
    private static final LocalDate DEC_12 = RosterWorld.DEC_1.plusDays(11);

    private final RosterWorld world = new RosterWorld();
    private final UUID minji = world.people.get(0);
    private final UUID seoyeon = world.people.get(1);
    private final UUID kim = world.people.get(2);

    // ---- 게시된 근무표 ----

    @Test
    void aPublishedRosterGetsCalendarSchedulesFromTodayAndOneNoticeEvenWhenRepeated() {
        Roster roster = world.create.create(world.owner, world.teamId, world.lightRoster(List.of(minji, seoyeon)));
        RosterMember yujin = world.members.addGuest(world.owner, roster.id(), guest("유진"));
        world.start.start(world.owner, roster.id());
        paint(roster, yujin.memberId(), RosterWorld.DEC_1);
        paint(roster, yujin.memberId(), DEC_5);
        paint(roster, yujin.memberId(), DEC_12);
        publish(roster);
        RosterSnapshot before = world.view.get(world.owner, roster.id());
        int schedulesBefore = world.calendar.live.size();
        // 서울 12월 5일 낮 — 오늘(5일)은 바꿀 수 있는 날이라 "오늘 이후"에 든다(S5 ①).
        world.clock.set(Instant.parse("2026-12-05T03:00:00Z"));

        ConvertRosterGuest.Conversion preview = world.convert.preview(world.owner, roster.id(), yujin.memberId(), kim);
        assertThat(preview.published()).isTrue();
        assertThat(preview.upcomingShifts()).isEqualTo(2);
        assertThat(preview.pastShifts()).isEqualTo(1);
        assertThat(preview.violations()).isEmpty();

        ConvertRosterGuest.Conversion done = world.convert.convert(world.owner, roster.id(), yujin.memberId(), kim, 0);

        assertThat(done.already()).isFalse();
        RosterSnapshot after = world.view.get(world.owner, roster.id());
        RosterMember account = after.member(yujin.memberId()).orElseThrow();
        assertThat(account.accountId()).as("근무 멤버 번호는 그대로 회원 줄이 된다").isEqualTo(kim);
        assertThat(account.guestName()).isNull();
        assertThat(account.positionIds()).isEqualTo(yujin.positionIds());
        assertThat(after.guests()).isEmpty();
        assertThat(after.assignments()).as("칸은 고치지 않는다").isEqualTo(before.assignments());
        assertThat(world.calendar.live.values())
                .hasSize(schedulesBefore + 2)
                .filteredOn(entry -> entry.userId().equals(kim))
                .extracting(ShiftEntry::startAt)
                .extracting(at -> at.toLocalDate())
                .as("지난 칸(1일)은 일정이 없다 — 기록만 옮긴다")
                .containsExactlyInAnyOrder(DEC_5, DEC_12);
        assertThat(world.rosters.publishedSnapshot(roster.id()).orElseThrow().memberOf(kim))
                .as("게시본에서도 그 회원의 칸이다")
                .isPresent();
        assertThat(world.converted)
                .singleElement()
                .isEqualTo(new RosterGuestConverted(roster.id(), world.teamId, "12월 근무표", yujin.memberId(), kim, 2));

        ConvertRosterGuest.Conversion again = world.convert.convert(world.owner, roster.id(), yujin.memberId(), kim, 0);

        assertThat(again.already()).as("같은 요청이 다시 오면 아무것도 하지 않는다").isTrue();
        assertThat(world.converted).as("알림은 한 번").hasSize(1);
        assertThat(world.calendar.live).hasSize(schedulesBefore + 2);

        // 다음 게시는 이어 둔 일정을 그대로 쓴다 — 다시 만들지 않고, "올라왔어요"도 다시 가지 않는다.
        int announcements = world.announced.size();
        publish(roster);
        assertThat(world.calendar.live).hasSize(schedulesBefore + 2);
        assertThat(world.announced.subList(announcements, world.announced.size()))
                .flatExtracting(announcement -> announcement.notices())
                .noneMatch(notice -> notice.userId().equals(kim));
    }

    @Test
    void noNoticeWhenNoShiftIsLeftFromToday() {
        Roster roster = world.create.create(world.owner, world.teamId, world.lightRoster(List.of(minji, seoyeon)));
        RosterMember yujin = world.members.addGuest(world.owner, roster.id(), guest("유진"));
        world.start.start(world.owner, roster.id());
        paint(roster, yujin.memberId(), RosterWorld.DEC_1);
        publish(roster);
        world.clock.set(Instant.parse("2026-12-05T03:00:00Z"));

        world.convert.convert(world.owner, roster.id(), yujin.memberId(), kim, 0);

        assertThat(world.converted).as("오늘 이후 근무가 없으면 알리지 않는다").isEmpty();
        assertThat(world.calendar.live.values())
                .noneMatch(entry -> entry.userId().equals(kim));
    }

    // ---- 게시 전 ----

    @Test
    void beforePublishItOnlySwapsTheRowAndReCopiesTheRuleBookPairs() {
        RosterTemplate paired = RosterTemplate.create(
                world.teamId,
                world.owner,
                "짝",
                RuleBook.of(
                        world.light.body().positions(),
                        world.light.body().shifts(),
                        world.light.body().demand(),
                        world.light.body().holidayMode(),
                        null,
                        List.of(new Pair(PairKind.APART, kim, minji, null, null, true))),
                RosterWorld.NOW);
        world.templates.insert(paired);
        NewRoster base = world.lightRoster(List.of(minji, seoyeon));
        Roster roster = world.create.create(
                world.owner,
                world.teamId,
                new NewRoster(
                        base.title(),
                        base.startDate(),
                        base.endDate(),
                        base.mode(),
                        paired.id(),
                        null,
                        base.members(),
                        base.dayDemands()));
        RosterMember yujin = world.members.addGuest(world.owner, roster.id(), guest("유진"));
        assertThat(world.view.get(world.owner, roster.id()).roster().rules().pairs())
                .isEmpty();

        world.convert.convert(world.owner, roster.id(), yujin.memberId(), kim, null);

        RosterSnapshot after = world.view.get(world.owner, roster.id());
        assertThat(after.memberOf(kim)).map(RosterMember::memberId).contains(yujin.memberId());
        assertThat(after.roster().rules().pairs())
                .as("근무 규칙에서 그 회원이 든 짝을 다시 담는다")
                .containsExactly(
                        new Pair(PairKind.APART, yujin.memberId(), world.member(roster.id(), minji), null, null, true));
        assertThat(world.calendar.live).isEmpty();
        assertThat(world.converted).isEmpty();
    }

    @Test
    void convertsWhileRequestsAreOpen() {
        Roster roster = world.create.create(
                world.owner,
                world.teamId,
                new NewRoster(
                        "신청 근무표",
                        RosterWorld.DEC_1,
                        RosterWorld.DEC_1.plusDays(13),
                        RosterMode.REQUESTS,
                        world.light.id(),
                        RosterWorld.NOW.plus(Duration.ofDays(3)),
                        List.of(world.barista(minji), world.barista(seoyeon)),
                        List.of(),
                        null,
                        null,
                        null,
                        SEOUL,
                        List.of(guest("유진")),
                        List.of()));
        world.window.open(world.owner, roster.id());
        UUID yujin =
                world.view.get(world.owner, roster.id()).guests().getFirst().memberId();

        world.convert.convert(world.owner, roster.id(), yujin, kim, 0);

        RosterSnapshot after = world.view.get(world.owner, roster.id());
        assertThat(after.roster().status()).isEqualTo(RosterStatus.REQUESTING);
        assertThat(after.memberOf(kim)).isPresent();
        var status = world.requestStatus.status(world.owner, roster.id());
        assertThat(status.members()).as("이제 회원 멤버라 미신청 수·다시 알리기에 든다").hasSize(3).noneMatch(status::guest);
    }

    // ---- 다시 셈 ----

    @Test
    void violationsAcrossTheTargetsPreviousRosterMustMatchWhatWasSeenAndMarkTheCellsForced() {
        Roster november = world.start.start(
                world.owner,
                world.create
                        .create(
                                world.owner,
                                world.teamId,
                                new NewRoster(
                                        "11월 끝",
                                        LocalDate.of(2026, 11, 24),
                                        LocalDate.of(2026, 11, 30),
                                        RosterMode.DIRECT,
                                        world.light.id(),
                                        null,
                                        List.of(world.barista(kim), world.barista(minji)),
                                        List.of()))
                        .id());
        for (int day = 26; day <= 30; day++) {
            paint(november, kim, LocalDate.of(2026, 11, day));
        }
        publish(november);
        Roster roster = world.create.create(world.owner, world.teamId, world.lightRoster(List.of(minji, seoyeon)));
        RosterMember yujin = world.members.addGuest(world.owner, roster.id(), guest("유진"));
        world.start.start(world.owner, roster.id());
        paint(roster, yujin.memberId(), RosterWorld.DEC_1);
        paint(roster, yujin.memberId(), DEC_2);
        publish(roster);

        ConvertRosterGuest.Conversion preview = world.convert.preview(world.owner, roster.id(), yujin.memberId(), kim);
        assertThat(preview.violations())
                .as("앞 근무표의 5일에 이어 7일 연속")
                .extracting(violation -> violation.kind())
                .contains(ViolationKind.MAX_CONSECUTIVE_DAYS);
        int seen = preview.violations().size();

        assertThatThrownBy(() -> world.convert.convert(world.owner, roster.id(), yujin.memberId(), kim, 0))
                .as("확인 창이 본 수와 다르면 지금 어김과 함께 막는다")
                .isInstanceOfSatisfying(RosterConversionUnconfirmedException.class, e -> assertThat(e.violations())
                        .hasSize(seen));
        assertThat(world.view.get(world.owner, roster.id()).guests())
                .as("막히면 바꾸지 않는다")
                .hasSize(1);
        assertThat(world.converted).isEmpty();

        world.convert.convert(world.owner, roster.id(), yujin.memberId(), kim, seen);

        assertThat(world.view.get(world.owner, roster.id()).assignments())
                .filteredOn(cell -> cell.memberId().equals(yujin.memberId()))
                .as("어김이 든 칸에 \"조건 어김\" 표시 — 다듬기")
                .allMatch(RosterAssignment::forced);
        assertThat(world.rosters.publishedSnapshot(roster.id()).orElseThrow().assignments())
                .filteredOn(cell -> cell.memberId().equals(yujin.memberId()))
                .as("게시본에도")
                .hasSize(2)
                .allMatch(RosterAssignment::forced);
        assertThat(world.converted).singleElement().satisfies(notice -> assertThat(notice.addedShifts())
                .isEqualTo(2));
    }

    // ---- 막기 ----

    @Test
    void onlyTheOwnerConvertsAnActiveGuestToATeamMemberNotOnTheRoster() {
        Roster roster = world.create.create(world.owner, world.teamId, world.lightRoster(List.of(minji, seoyeon)));
        RosterMember yujin = world.members.addGuest(world.owner, roster.id(), guest("유진"));
        UUID minjiRow = world.member(roster.id(), minji);

        assertThatThrownBy(() -> world.convert.convert(minji, roster.id(), yujin.memberId(), kim, 0))
                .isInstanceOf(FixedRosterTeams.NotOwner.class);
        assertThatThrownBy(() -> world.convert.convert(world.owner, roster.id(), minjiRow, kim, 0))
                .as("회원 멤버는 전환하지 않는다")
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.NOT_GUEST));
        assertThatThrownBy(() -> world.convert.convert(world.owner, roster.id(), UUID.randomUUID(), kim, 0))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.NOT_ROSTER_MEMBER));
        assertThatThrownBy(
                        () -> world.convert.convert(world.owner, roster.id(), yujin.memberId(), UUID.randomUUID(), 0))
                .as("대상은 모임 멤버")
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.NOT_TEAM_MEMBER));
        assertThatThrownBy(() -> world.convert.convert(world.owner, roster.id(), yujin.memberId(), seoyeon, 0))
                .as("이미 근무할 멤버면 두 줄의 칸이 겹칠 수 있다")
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.ALREADY_ROSTER_MEMBER));
    }

    @Test
    void aLeftRowStillCountsAsOnTheRosterAndALeftGuestCannotBeConverted() {
        Roster roster = world.create.create(world.owner, world.teamId, world.lightRoster(List.of(minji, seoyeon)));
        RosterMember yujin = world.members.addGuest(world.owner, roster.id(), guest("유진"));
        RosterMember daeun = world.members.addGuest(world.owner, roster.id(), guest("다은"));
        world.start.start(world.owner, roster.id());
        paint(roster, minji, RosterWorld.DEC_1);
        publish(roster);
        world.members.remove(world.owner, roster.id(), seoyeon);
        world.members.removeGuest(world.owner, roster.id(), daeun.memberId());

        assertThatThrownBy(() -> world.convert.convert(world.owner, roster.id(), yujin.memberId(), seoyeon, 0))
                .as("빠진 줄도 이 근무표의 회원 줄이다")
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.ALREADY_ROSTER_MEMBER));
        assertThatThrownBy(() -> world.convert.convert(world.owner, roster.id(), daeun.memberId(), kim, 0))
                .as("뺀 임시 멤버는 전환하지 않는다")
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.NOT_ROSTER_MEMBER));
    }

    @Test
    void anEndedRosterOrARunningSolveBlocksTheConversion() {
        Roster roster = world.create.create(world.owner, world.teamId, world.lightRoster(List.of(minji, seoyeon)));
        RosterMember yujin = world.members.addGuest(world.owner, roster.id(), guest("유진"));
        world.start.start(world.owner, roster.id());

        world.startSolve.start(world.owner, roster.id(), new Command(SolveKind.FULL, null, null, null, null, null));
        assertThatThrownBy(() -> world.convert.preview(world.owner, roster.id(), yujin.memberId(), kim))
                .as("계산이 대기·실행 중이면 막는다(S4)")
                .isInstanceOfSatisfying(RosterStateException.class, e -> assertThat(e.reason())
                        .isEqualTo(RosterStateException.Reason.SOLVING));
        assertThatThrownBy(() -> world.convert.convert(world.owner, roster.id(), yujin.memberId(), kim, 0))
                .isInstanceOfSatisfying(RosterStateException.class, e -> assertThat(e.reason())
                        .isEqualTo(RosterStateException.Reason.SOLVING));
        world.drainSolves();

        world.clock.set(Instant.parse("2027-01-01T03:00:00Z"));
        assertThatThrownBy(() -> world.convert.convert(world.owner, roster.id(), yujin.memberId(), kim, 0))
                .as("끝난 근무표는 전환하지 않는다(S3)")
                .isInstanceOfSatisfying(RosterStateException.class, e -> assertThat(e.reason())
                        .isEqualTo(RosterStateException.Reason.ENDED));
        world.clock.set(Instant.parse("2026-12-31T03:00:00Z"));
        world.convert.convert(world.owner, roster.id(), yujin.memberId(), kim, 0);
        assertThat(world.view.get(world.owner, roster.id()).memberOf(kim))
                .as("마지막 날까지는 된다")
                .isPresent();
    }

    // ---- 도움 ----

    private static GuestInput guest(String name) {
        return new GuestInput(name, List.of(BARISTA), null);
    }

    /** 칸 주인을 앱처럼 응답 번호로 가리킨다 — 회원이면 회원 번호, 임시 멤버면 근무 멤버 번호. */
    private void paint(Roster roster, UUID person, LocalDate date) {
        world.assign.replaceDays(
                world.owner,
                roster.id(),
                List.of(new DayChange(person, date, List.of(new DayChange.ShiftChoice(OPEN, BARISTA, false)))));
    }

    private void publish(Roster roster) {
        int open = world.check.warnings(world.owner, roster.id()).openWarnings();
        world.publish.publish(world.owner, roster.id(), SEOUL, open);
    }
}
