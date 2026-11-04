package com.jaeychoi.omnime.domain.roster.manage;

import static com.jaeychoi.omnime.domain.roster.RosterFixtures.BARISTA;
import static com.jaeychoi.omnime.domain.roster.RosterFixtures.CLOSE;
import static com.jaeychoi.omnime.domain.roster.RosterFixtures.OPEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.roster.AssignmentOrigin;
import com.jaeychoi.omnime.domain.roster.FixedRosterTeams;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException.Reason;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterStateException;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.ask.AskRosterMember.NewAsk;
import com.jaeychoi.omnime.domain.roster.ask.AskStatus;
import com.jaeychoi.omnime.domain.roster.ask.RosterAsk;
import com.jaeychoi.omnime.domain.roster.ask.RosterAskNotFoundException;
import com.jaeychoi.omnime.domain.roster.check.RosterPrecheckFailedException;
import com.jaeychoi.omnime.domain.roster.check.ViolationKind;
import com.jaeychoi.omnime.domain.roster.request.RequestDay;
import com.jaeychoi.omnime.domain.roster.request.RequestInput;
import com.jaeychoi.omnime.domain.roster.request.RequestKind;
import com.jaeychoi.omnime.domain.roster.request.RequestSheet;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolveRun;
import com.jaeychoi.omnime.domain.roster.solve.RunStatus;
import com.jaeychoi.omnime.domain.roster.solve.RunTrigger;
import com.jaeychoi.omnime.domain.roster.solve.SolveKind;
import com.jaeychoi.omnime.domain.roster.solve.SolveOutcome;
import com.jaeychoi.omnime.domain.roster.view.RosterCard;
import com.jaeychoi.omnime.domain.roster.view.RosterCardState;

/**
 * 신청 받기 — 열기·보내기·다시 알리기·마감 하루 전·마감·물어보기. 서버는 앱을 믿지 않는다: 쓸 때마다 사람·상태·마감·상한·날짜·근무를 다시
 * 본다. 같은 알림은 두 번 가지 않는다.
 *
 * <p>근무표는 12월 1일부터 14일, "오픈만" 근무 규칙(오픈 바리스타 하루 1명), 바리스타 민지·서연과 모임장이다. 마감은 11월 23일 03:00Z다.
 */
class RosterRequestsTest {

    private static final Instant DEADLINE = RosterWorld.NOW.plus(Duration.ofDays(3));
    private static final LocalDate DEC_3 = RosterWorld.DEC_1.plusDays(2);

    private final RosterWorld world = new RosterWorld();
    private final UUID minji = world.people.get(0);
    private final UUID seoyeon = world.people.get(1);
    private final UUID outsider = world.people.get(7);

    // ---- 만들기·마감 ----

    @Test
    void aRequestsRosterNeedsATimezoneAndADeadlineBeforeItsFirstDay() {
        Roster roster = create();
        assertThat(roster.timezone()).hasToString("Asia/Seoul");

        assertThatThrownBy(() -> world.create.create(
                        world.owner,
                        world.teamId,
                        withTimezone(world.requestsRoster(world.light.id(), 14, DEADLINE, List.of()), null)))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.TIMEZONE_REQUIRED));
        for (Instant wrong : List.of(
                RosterWorld.NOW.minusSeconds(1),
                Instant.parse("2026-11-30T15:00:00Z"),
                Instant.parse("2026-12-02T00:00:00Z"))) {
            assertThatThrownBy(() -> world.create.create(
                            world.owner, world.teamId, world.requestsRoster(world.light.id(), 14, wrong, List.of())))
                    .as("마감 %s", wrong)
                    .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                            .isEqualTo(Reason.INVALID_DEADLINE));
        }
        assertThatThrownBy(() -> world.create.create(
                        world.owner, world.teamId, world.requestsRoster(world.light.id(), 14, null, List.of())))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.INVALID_DEADLINE));
    }

    @Test
    void theDeadlineMovesOnlyWhileDraftingOrStillRequesting() {
        Roster roster = create();
        Instant later = DEADLINE.plus(Duration.ofDays(1));

        assertThat(world.update
                        .update(world.owner, roster.id(), new UpdateRoster.Changes(null, null, null, null, later))
                        .requestDeadline())
                .isEqualTo(later);
        assertThatThrownBy(() -> world.update.update(
                        world.owner,
                        roster.id(),
                        new UpdateRoster.Changes(null, null, null, null, Instant.parse("2026-12-05T00:00:00Z"))))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.INVALID_DEADLINE));
        world.window.open(world.owner, roster.id());
        assertThat(world.update
                        .update(world.owner, roster.id(), new UpdateRoster.Changes(null, null, null, null, DEADLINE))
                        .requestDeadline())
                .as("받는 중에는 앞당길 수도 있다")
                .isEqualTo(DEADLINE);

        world.clock.set(DEADLINE);
        assertThatThrownBy(() -> world.update.update(
                        world.owner, roster.id(), new UpdateRoster.Changes(null, null, null, null, later)))
                .isInstanceOfSatisfying(RosterStateException.class, e -> assertThat(e.reason())
                        .isEqualTo(RosterStateException.Reason.REQUESTS_CLOSED));
        world.window.close(world.owner, roster.id());
        assertThatThrownBy(() -> world.update.update(
                        world.owner, roster.id(), new UpdateRoster.Changes(null, null, null, null, later)))
                .as("닫으면 대안 고르기라 마감을 옮기지 않는다")
                .isInstanceOfSatisfying(RosterStateException.class, e -> assertThat(e.reason())
                        .isEqualTo(RosterStateException.Reason.NOT_CHANGEABLE));
        world.seedEditing(roster);
        assertThatThrownBy(() -> world.update.update(
                        world.owner, roster.id(), new UpdateRoster.Changes(null, null, null, null, later)))
                .isInstanceOfSatisfying(RosterStateException.class, e -> assertThat(e.reason())
                        .isEqualTo(RosterStateException.Reason.NOT_CHANGEABLE));
        Roster direct = world.create.create(world.owner, world.teamId, world.lightRoster(List.of(minji)));
        assertThatThrownBy(() -> world.update.update(
                        world.owner, direct.id(), new UpdateRoster.Changes(null, null, null, null, later)))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.REQUEST_DEADLINE_NOT_ALLOWED));
    }

    // ---- 열기 ----

    @Test
    void openingTellsEveryWorkingMemberButTheOwnerOnce() {
        Roster roster = create();

        assertThat(world.window.open(world.owner, roster.id()).status()).isEqualTo(RosterStatus.REQUESTING);
        assertThat(world.window.open(world.owner, roster.id()).status()).isEqualTo(RosterStatus.REQUESTING);

        assertThat(world.requestNotices).containsExactlyInAnyOrder("opened:" + minji, "opened:" + seoyeon);
        assertThatThrownBy(() -> world.window.open(minji, roster.id())).isInstanceOf(FixedRosterTeams.NotOwner.class);
    }

    @Test
    void openingIsOnlyForARequestsDraftThatPassesThePrecheck() {
        Roster direct = world.create.create(world.owner, world.teamId, world.lightRoster(List.of(minji)));
        Roster empty = world.create.create(
                world.owner, world.teamId, world.requestsRoster(world.light.id(), 14, DEADLINE, List.of()));

        assertThatThrownBy(() -> world.window.open(world.owner, direct.id()))
                .isInstanceOfSatisfying(RosterStateException.class, e -> assertThat(e.reason())
                        .isEqualTo(RosterStateException.Reason.NOT_REQUESTS_MODE));
        assertThatThrownBy(() -> world.window.open(world.owner, empty.id()))
                .isInstanceOf(RosterPrecheckFailedException.class);
        assertThat(world.requestNotices).isEmpty();
    }

    // ---- 보내기 ----

    @Test
    void aWorkingMemberSubmitsAndReplacesTheirWholeRequest() {
        Roster roster = open();

        RequestSheet first = world.submit.submit(
                minji,
                roster.id(),
                new RequestInput(
                        List.of(
                                new RequestDay(DEC_3, RequestKind.UNAVAILABLE, null),
                                new RequestDay(RosterWorld.DEC_1, RequestKind.SHIFT_WISH, OPEN)),
                        8,
                        "  주말엔 쉬고 싶어요  "));
        world.clock.set(RosterWorld.NOW.plusSeconds(60));
        RequestSheet second = world.submit.submit(
                minji,
                roster.id(),
                new RequestInput(List.of(new RequestDay(DEC_3, RequestKind.OFF_WISH, null)), null, null));

        assertThat(first.request().days()).extracting(RequestDay::date).containsExactly(RosterWorld.DEC_1, DEC_3);
        assertThat(first.request().note()).isEqualTo("주말엔 쉬고 싶어요");
        assertThat(first.limits().maxOffWishes()).isEqualTo(4);
        assertThat(first.limits().maxUnavailable()).as("기간의 절반").isEqualTo(7);
        assertThat(second.request().days()).singleElement().satisfies(day -> assertThat(day.kind())
                .isEqualTo(RequestKind.OFF_WISH));
        assertThat(second.request().desiredShiftCount()).isNull();
        assertThat(world.submit.view(minji, roster.id()).request().submittedAt())
                .isEqualTo(RosterWorld.NOW.plusSeconds(60));
        assertThat(world.submit.view(minji, roster.id()).open()).isTrue();
    }

    @Test
    void theServerChecksEveryRequestAgainstTheRosterRules() {
        Roster roster = open();

        assertRefused(
                roster,
                List.of(new RequestDay(LocalDate.of(2026, 12, 15), RequestKind.OFF_WISH, null)),
                null,
                null,
                Reason.DATE_OUTSIDE_PERIOD);
        assertRefused(
                roster,
                List.of(
                        new RequestDay(DEC_3, RequestKind.OFF_WISH, null),
                        new RequestDay(DEC_3, RequestKind.UNAVAILABLE, null)),
                null,
                null,
                Reason.DUPLICATE_CELL);
        assertRefused(
                roster,
                List.of(new RequestDay(DEC_3, RequestKind.SHIFT_WISH, "nope")),
                null,
                null,
                Reason.UNKNOWN_SHIFT);
        assertRefused(
                roster, List.of(new RequestDay(DEC_3, RequestKind.SHIFT_WISH, null)), null, null, Reason.UNKNOWN_SHIFT);
        assertRefused(
                roster, List.of(new RequestDay(DEC_3, RequestKind.OFF_WISH, OPEN)), null, null, Reason.UNKNOWN_SHIFT);
        assertRefused(roster, List.of(new RequestDay(DEC_3, null, null)), null, null, Reason.INVALID_REQUEST);
        assertRefused(roster, days(5, RequestKind.OFF_WISH), null, null, Reason.TOO_MANY_OFF_WISHES);
        assertRefused(roster, days(8, RequestKind.UNAVAILABLE), null, null, Reason.TOO_MANY_UNAVAILABLE);
        assertRefused(roster, List.of(), 15, null, Reason.INVALID_DESIRED_SHIFT_COUNT);
        assertRefused(roster, List.of(), -1, null, Reason.INVALID_DESIRED_SHIFT_COUNT);
        assertRefused(roster, List.of(), null, "가".repeat(201), Reason.REQUEST_NOTE_TOO_LONG);

        assertThatThrownBy(() -> world.submit.submit(
                        minji, roster.id(), new RequestInput(days(5, RequestKind.OFF_WISH), null, null)))
                .isInstanceOfSatisfying(
                        InvalidRosterException.class, e -> assertThat(e.limit()).contains(4));
        assertThat(world.submit
                        .submit(
                                minji,
                                roster.id(),
                                new RequestInput(days(7, RequestKind.UNAVAILABLE), 14, "가".repeat(200)))
                        .request()
                        .count(RequestKind.UNAVAILABLE))
                .isEqualTo(7);
    }

    @Test
    void onlyItsWorkingMembersSeeTheRequestAndOnlyWhileItIsOpenTheyCanSend() {
        Roster roster = create();
        assertThatThrownBy(() -> world.submit.view(minji, roster.id()))
                .as("열기 전에는 없다")
                .isInstanceOf(RosterNotFoundException.class);
        world.window.open(world.owner, roster.id());

        assertThatThrownBy(() -> world.submit.view(outsider, roster.id()))
                .as("근무하지 않는 모임 멤버")
                .isInstanceOf(RosterNotFoundException.class);
        assertThatThrownBy(() -> world.submit.view(world.owner, roster.id()))
                .as("근무하지 않는 모임장")
                .isInstanceOf(RosterNotFoundException.class);
        assertThatThrownBy(() -> world.submit.view(UUID.randomUUID(), roster.id()))
                .isInstanceOf(FixedRosterTeams.NotMember.class);
        assertThatThrownBy(() -> world.submit.submit(outsider, roster.id(), new RequestInput(List.of(), null, null)))
                .isInstanceOf(RosterNotFoundException.class);

        world.clock.set(DEADLINE);
        assertThat(world.submit.view(minji, roster.id()).open()).isFalse();
        assertThatThrownBy(() -> world.submit.submit(minji, roster.id(), new RequestInput(List.of(), null, null)))
                .isInstanceOfSatisfying(RosterStateException.class, e -> assertThat(e.reason())
                        .isEqualTo(RosterStateException.Reason.REQUESTS_CLOSED));
    }

    // ---- 모임장의 현황·다시 알리기 ----

    @Test
    void onlyTheOwnerSeesWhoSubmittedAndWhatTheyAsked() {
        Roster roster = open();
        world.submit.submit(
                minji,
                roster.id(),
                new RequestInput(List.of(new RequestDay(DEC_3, RequestKind.OFF_WISH, null)), null, "메모"));

        var status = world.requestStatus.status(world.owner, roster.id());

        assertThat(status.open()).isTrue();
        assertThat(status.submittedCount()).isEqualTo(1);
        assertThat(status.members())
                .extracting(request -> world.accountOf(request.memberId()))
                .containsExactly(minji, seoyeon);
        assertThat(world.requestStatus.of(world.owner, roster.id(), minji).note())
                .isEqualTo("메모");
        assertThat(world.requestStatus.of(world.owner, roster.id(), seoyeon).submitted())
                .isFalse();
        assertThatThrownBy(() -> world.requestStatus.status(minji, roster.id()))
                .isInstanceOf(FixedRosterTeams.NotOwner.class);
        assertThatThrownBy(() -> world.requestStatus.of(world.owner, roster.id(), outsider))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.NOT_ROSTER_MEMBER));
    }

    @Test
    void remindingReachesEachLateMemberOncePerDay() {
        Roster roster = open();
        world.submit.submit(minji, roster.id(), new RequestInput(List.of(), null, null));
        world.requestNotices.clear();

        assertThat(world.window.remind(world.owner, roster.id())).isEqualTo(1);
        assertThat(world.window.remind(world.owner, roster.id())).isZero();
        world.clock.set(RosterWorld.NOW.plus(Duration.ofDays(1)));
        assertThat(world.window.remind(world.owner, roster.id())).isEqualTo(1);

        assertThat(world.requestNotices)
                .containsExactly("reminded:2026-11-20:" + seoyeon, "reminded:2026-11-21:" + seoyeon);
        world.clock.set(DEADLINE);
        assertThatThrownBy(() -> world.window.remind(world.owner, roster.id()))
                .isInstanceOfSatisfying(RosterStateException.class, e -> assertThat(e.reason())
                        .isEqualTo(RosterStateException.Reason.REQUESTS_CLOSED));
    }

    // ---- 정기 작업 ----

    @Test
    void theDueNoticeGoesOnceADayBeforeTheDeadlineToThoseWhoHaveNotSent() {
        Roster roster = open();
        world.submit.submit(minji, roster.id(), new RequestInput(List.of(), null, null));
        world.requestNotices.clear();

        world.clock.set(DEADLINE.minus(Duration.ofHours(25)));
        assertThat(world.advance.notifyDue(10)).as("아직 이르다").isZero();
        world.clock.set(DEADLINE.minus(Duration.ofHours(24)));
        assertThat(world.advance.notifyDue(10)).isEqualTo(1);
        world.clock.set(DEADLINE.minus(Duration.ofHours(2)));
        assertThat(world.advance.notifyDue(10)).as("두 번 보내지 않는다").isZero();

        assertThat(world.requestNotices).containsExactly("due:" + seoyeon);
    }

    /** 마감을 옮기면 새 마감의 "내일 마감돼요"가 한 번 더 간다 — 같은 마감으로는 두 번 가지 않는다. */
    @Test
    void movingTheDeadlineRearmsTheDueNoticeOnceForTheNewDeadline() {
        Roster roster = open();
        world.requestNotices.clear();
        world.clock.set(DEADLINE.minus(Duration.ofHours(24)));
        assertThat(world.advance.notifyDue(10)).isEqualTo(1);
        Instant later = DEADLINE.plus(Duration.ofDays(2));

        world.update.update(world.owner, roster.id(), new UpdateRoster.Changes(null, null, null, null, later));
        assertThat(world.advance.notifyDue(10)).as("새 마감까지는 아직 하루가 넘는다").isZero();
        world.clock.set(later.minus(Duration.ofHours(24)));
        assertThat(world.advance.notifyDue(10)).isEqualTo(1);
        assertThat(world.advance.notifyDue(10)).as("같은 마감으로 두 번 보내지 않는다").isZero();
        world.update.update(world.owner, roster.id(), new UpdateRoster.Changes(null, null, null, null, later));
        assertThat(world.advance.notifyDue(10)).as("같은 마감을 다시 보내도 표시는 그대로다").isZero();

        assertThat(world.requestNotices)
                .filteredOn(notice -> notice.startsWith("due:"))
                .containsExactly("due:" + minji, "due:" + seoyeon, "due:" + minji, "due:" + seoyeon);
        assertThat(world.requestNotices)
                .as("같은 마감을 다시 보내면 바뀜 알림도 없다")
                .filteredOn(notice -> notice.startsWith("deadline:"))
                .containsExactly("deadline:" + later + ":" + minji, "deadline:" + later + ":" + seoyeon);
    }

    /**
     * 하루가 안 남은 때로 당기면 신청 받기 시작과 같이 "내일 마감돼요"를 보내지 않는다 — 마감 바뀜 알림이 새 마감을 말하며 대신 알린다(Q2
     * ①).
     */
    @Test
    void movingTheDeadlineToWithinADaySendsTheChangeInsteadOfTheDueNotice() {
        Roster roster = open();
        world.requestNotices.clear();
        Instant soon = RosterWorld.NOW.plus(Duration.ofHours(5));

        world.update.update(world.owner, roster.id(), new UpdateRoster.Changes(null, null, null, null, soon));

        assertThat(world.advance.notifyDue(10)).isZero();
        world.clock.set(soon.minus(Duration.ofHours(1)));
        assertThat(world.advance.notifyDue(10)).as("마감 직전에도 따로 가지 않는다").isZero();
        assertThat(world.requestNotices)
                .containsExactly("deadline:" + soon + ":" + minji, "deadline:" + soon + ":" + seoyeon);
    }

    // ---- 마감 바꾸기(Q1 ①·Q2 ①) ----

    /**
     * 받는 중에 마감을 옮기면 근무할 멤버 모두에게 한 번 — 이미 낸 사람도, 바꾼 사람(근무하는 모임장)과 떠난 사람·근무하지 않는 멤버는 빼고.
     * 같은 값을 다시 보내면 아무것도 가지 않는다.
     */
    @Test
    void aMovedDeadlineTellsEveryWorkingMemberButWhoMovedIt() {
        UUID jiho = world.people.get(2);
        Roster roster = world.create.create(
                world.owner,
                world.teamId,
                world.requestsRoster(
                        world.light.id(),
                        14,
                        DEADLINE,
                        List.of(
                                world.barista(world.owner),
                                world.barista(minji),
                                world.barista(seoyeon),
                                world.barista(jiho))));
        world.window.open(world.owner, roster.id());
        world.submit.submit(minji, roster.id(), new RequestInput(List.of(), null, null));
        world.teams.leave(world.teamId, jiho);
        world.members.departTeam(world.teamId, jiho);
        world.requestNotices.clear();
        Instant later = DEADLINE.plus(Duration.ofDays(2));

        world.update.update(world.owner, roster.id(), new UpdateRoster.Changes(null, null, null, null, later));
        world.update.update(world.owner, roster.id(), new UpdateRoster.Changes(null, null, null, null, later));
        world.update.update(world.owner, roster.id(), new UpdateRoster.Changes("12월 근무표(수정)", null, null, null));

        assertThat(world.requestNotices)
                .containsExactly("deadline:" + later + ":" + minji, "deadline:" + later + ":" + seoyeon);
        assertThat(world.rosters.find(roster.id()).orElseThrow().requestDeadline())
                .isEqualTo(later);
    }

    /** 만드는 중에는 멤버가 아직 모른다 — 마감을 옮겨도 보내지 않는다. 열 때의 알림이 새 마감을 말한다. */
    @Test
    void aDraftDeadlineMovesSilently() {
        Roster roster = create();
        Instant later = DEADLINE.plus(Duration.ofDays(1));

        world.update.update(world.owner, roster.id(), new UpdateRoster.Changes(null, null, null, null, later));

        assertThat(world.requestNotices).isEmpty();
        world.window.open(world.owner, roster.id());
        assertThat(world.requestNotices).containsExactly("opened:" + minji, "opened:" + seoyeon);
    }

    /**
     * 모임장만 바꾼다 — 근무하는 멤버도, 모임장을 넘긴 옛 모임장도, 모임 밖 사람도 모임 쪽 거절을 받는다(앱에서 403·404는 E2E가 본다).
     * 지운 근무표는 없는 근무표다. 거절되면 마감도 알림도 그대로다.
     */
    @Test
    void onlyTheCurrentOwnerMovesTheDeadline() {
        Roster roster = open();
        world.requestNotices.clear();
        Instant later = DEADLINE.plus(Duration.ofDays(1));
        UpdateRoster.Changes move = new UpdateRoster.Changes(null, null, null, null, later);

        assertThatThrownBy(() -> world.update.update(minji, roster.id(), move))
                .isInstanceOf(FixedRosterTeams.NotOwner.class);
        assertThatThrownBy(() -> world.update.update(UUID.randomUUID(), roster.id(), move))
                .isInstanceOf(FixedRosterTeams.NotOwner.class);
        Set<UUID> everyone = new java.util.HashSet<>(world.people);
        everyone.add(world.owner);
        world.teams.team(world.teamId, minji, everyone);
        assertThatThrownBy(() -> world.update.update(world.owner, roster.id(), move))
                .as("모임장을 넘긴 뒤의 옛 모임장")
                .isInstanceOf(FixedRosterTeams.NotOwner.class);
        assertThat(world.rosters.find(roster.id()).orElseThrow().requestDeadline())
                .isEqualTo(DEADLINE);
        assertThat(world.requestNotices).isEmpty();

        world.update.update(minji, roster.id(), move);
        assertThat(world.requestNotices)
                .as("새 모임장이 바꾸면 바꾼 사람 빼고 근무할 멤버에게")
                .containsExactly("deadline:" + later + ":" + seoyeon);

        world.delete.delete(minji, roster.id());
        assertThatThrownBy(() -> world.update.update(
                        minji, roster.id(), new UpdateRoster.Changes(null, null, null, null, later.plusSeconds(60))))
                .isInstanceOf(RosterNotFoundException.class);
    }

    /** 거절된 바꾸기(마감 지남·닫힘·범위 밖)는 알림을 보내지 않는다. */
    @Test
    void aRefusedMoveSendsNothing() {
        Roster roster = open();
        world.requestNotices.clear();

        for (Instant wrong :
                List.of(RosterWorld.NOW.minusSeconds(1), RosterWorld.NOW, Instant.parse("2026-11-30T15:00:00Z"))) {
            assertThatThrownBy(() -> world.update.update(
                            world.owner, roster.id(), new UpdateRoster.Changes(null, null, null, null, wrong)))
                    .as("마감 %s", wrong)
                    .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                            .isEqualTo(Reason.INVALID_DEADLINE));
        }
        assertThat(world.update
                        .update(
                                world.owner,
                                roster.id(),
                                new UpdateRoster.Changes(null, null, null, null, Instant.parse("2026-11-30T14:59:59Z")))
                        .requestDeadline())
                .as("첫날 0시(서울) 바로 전까지")
                .isEqualTo(Instant.parse("2026-11-30T14:59:59Z"));
        world.requestNotices.clear();
        world.clock.set(Instant.parse("2026-11-30T14:59:59Z"));
        assertThatThrownBy(() -> world.update.update(
                        world.owner, roster.id(), new UpdateRoster.Changes(null, null, null, null, DEADLINE)))
                .isInstanceOfSatisfying(RosterStateException.class, e -> assertThat(e.reason())
                        .isEqualTo(RosterStateException.Reason.REQUESTS_CLOSED));

        assertThat(world.requestNotices).isEmpty();
    }

    /**
     * 상태·마감은 근무표를 잠근 뒤 다시 읽어 본다 — 문(모임장 확인)을 지난 뒤 잠그기 전에 정기 작업이 마감에 닫았으면 바꾸지 않는다. 거꾸로
     * 마감 전에 늦췄으면 옛 마감이 지나도 정기 작업은 닫지 않는다(그쪽도 잠근 뒤 다시 읽는다).
     */
    @Test
    void theDeadlineIsCheckedAgainUnderTheRowLock() {
        Roster roster = open();
        world.requestNotices.clear();
        Instant later = DEADLINE.plus(Duration.ofDays(1));
        world.clock.set(DEADLINE);
        world.rosters.beforeLock = id -> {
            world.rosters.beforeLock = ignored -> {};
            assertThat(world.window.closeIfDue(id)).isTrue();
        };

        assertThatThrownBy(() -> world.update.update(
                        world.owner, roster.id(), new UpdateRoster.Changes(null, null, null, null, later)))
                .isInstanceOfSatisfying(RosterStateException.class, e -> assertThat(e.reason())
                        .isEqualTo(RosterStateException.Reason.NOT_CHANGEABLE));
        Roster closed = world.rosters.find(roster.id()).orElseThrow();
        assertThat(closed.status()).isEqualTo(RosterStatus.CHOOSING);
        assertThat(closed.requestDeadline()).isEqualTo(DEADLINE);
        assertThat(world.requestNotices).isEmpty();

        world.clock.set(RosterWorld.NOW);
        Roster other = open();
        world.clock.set(DEADLINE.minusSeconds(1));
        world.update.update(world.owner, other.id(), new UpdateRoster.Changes(null, null, null, null, later));
        world.clock.set(DEADLINE.plusSeconds(1));
        assertThat(world.window.closeIfDue(other.id())).as("늘린 마감 전이다").isFalse();
        assertThat(world.rosters.find(other.id()).orElseThrow().status()).isEqualTo(RosterStatus.REQUESTING);
    }

    @Test
    void theDeadlineClosesRequestsAndQueuesTheAlternativesOnce() {
        Roster roster = open();
        world.requestNotices.clear();

        world.clock.set(DEADLINE.minusSeconds(1));
        assertThat(world.advance.closeDue(10)).isZero();
        world.clock.set(DEADLINE);
        assertThat(world.advance.closeDue(1)).isEqualTo(1);
        assertThat(world.advance.closeDue(1)).as("계산이 이미 있으면 다시 닫지 않는다").isZero();
        assertThat(world.advance.notifyDue(10)).as("닫힌 근무표에 마감 하루 전은 없다").isZero();

        assertThat(world.view.get(world.owner, roster.id()).roster().status())
                .as("닫으면 바로 대안 고르기 — 계산 중은 계산이 말한다")
                .isEqualTo(RosterStatus.CHOOSING);
        assertThat(world.cards.of(world.owner, world.teamId).cards())
                .singleElement()
                .satisfies(card -> assertThat(card.state()).isEqualTo(RosterCardState.SOLVING));
        assertThat(world.solveRuns.all()).singleElement().satisfies(run -> {
            assertThat(run.kind()).isEqualTo(SolveKind.FULL);
            assertThat(run.status()).isEqualTo(RunStatus.QUEUED);
            assertThat(run.trigger()).isEqualTo(RunTrigger.REQUESTS_CLOSED);
        });
        assertThat(world.queued).hasSize(1);
        assertThat(world.requestNotices).as("마감 알림 대신 계산이 끝나면 알린다").isEmpty();

        world.drainSolves();

        assertThat(world.view.get(world.owner, roster.id()).roster().status()).isEqualTo(RosterStatus.CHOOSING);
        assertThat(world.solveNotices).containsExactly("FOUND:5");
    }

    /** 신청 때문에 그날 칸을 채울 사람이 모자라면 계산하지 않고 부족을 적어 모임장에게 먼저 묻는다(화면 4-1 ②). */
    @Test
    void aShortageFromRequestsIsReportedInsteadOfSolving() {
        Roster roster = open();
        world.submit.submit(
                minji,
                roster.id(),
                new RequestInput(List.of(new RequestDay(DEC_3, RequestKind.UNAVAILABLE, null)), null, null));
        world.submit.submit(
                seoyeon,
                roster.id(),
                new RequestInput(List.of(new RequestDay(DEC_3, RequestKind.UNAVAILABLE, null)), null, null));
        world.clock.set(DEADLINE);

        world.advance.closeDue(10);

        assertThat(world.queued).isEmpty();
        assertThat(world.solveRuns.all()).singleElement().satisfies(run -> {
            assertThat(run.status()).isEqualTo(RunStatus.DONE);
            assertThat(run.outcome()).isEqualTo(SolveOutcome.SHORTAGE);
            assertThat(run.shortages()).singleElement().satisfies(shortage -> {
                assertThat(shortage.date()).isEqualTo(DEC_3);
                assertThat(shortage.available()).isZero();
                assertThat(shortage.unavailableMemberIds().stream()
                                .map(world::accountOf)
                                .toList())
                        .containsExactlyInAnyOrder(minji, seoyeon);
            });
        });
        assertThat(world.solveNotices).containsExactly("SHORTAGE:0");
        assertThat(world.cards.of(world.owner, world.teamId).cards())
                .singleElement()
                .satisfies(card -> {
                    assertThat(card.state()).isEqualTo(RosterCardState.SOLVE_FAILED);
                    assertThat(card.solveOutcome()).isEqualTo(SolveOutcome.SHORTAGE);
                });
    }

    @Test
    void openingWithLessThanADayLeftDoesNotSendTheDueNoticeAfterwards() {
        Roster roster = create();
        world.clock.set(DEADLINE.minus(Duration.ofHours(3)));

        world.window.open(world.owner, roster.id());
        world.requestNotices.clear();

        assertThat(world.advance.notifyDue(10)).isZero();
        assertThat(world.requestNotices).isEmpty();
    }

    /**
     * 부족(SHORTAGE) 뒤 대안 고르기에서 "“안 돼요”를 낸 멤버에게 다시 묻기"(화면 4-1 ②) — 수락하면 그날 "안 돼요"가 빠지고 그 칸이 다듬기
     * revision에 직접 고친 칸으로 들어가, 다음 대안 다섯 계산이 그 칸을 고정한다.
     */
    @Test
    void anAcceptedAskWhileChoosingSolvesAgainKeepingTheAcceptedCell() {
        Roster roster = open();
        for (UUID member : List.of(minji, seoyeon)) {
            world.submit.submit(
                    member,
                    roster.id(),
                    new RequestInput(List.of(new RequestDay(DEC_3, RequestKind.UNAVAILABLE, null)), null, null));
        }
        world.window.close(world.owner, roster.id());
        assertThat(world.view.get(world.owner, roster.id()).roster().status()).isEqualTo(RosterStatus.CHOOSING);
        RosterSolveRun shortage = world.solveRuns.all().getFirst();
        assertThat(shortage.outcome()).isEqualTo(SolveOutcome.SHORTAGE);

        RosterAsk ask = world.ask.ask(world.owner, roster.id(), new NewAsk(minji, DEC_3, OPEN, BARISTA));
        world.ask.accept(minji, ask.id());

        assertThat(world.requests
                        .find(roster.id(), world.member(roster.id(), minji))
                        .orElseThrow()
                        .has(DEC_3, RequestKind.UNAVAILABLE))
                .isFalse();
        assertThat(world.view.get(world.owner, roster.id()).assignments())
                .singleElement()
                .satisfies(cell -> {
                    assertThat(world.accountOf(cell.memberId())).isEqualTo(minji);
                    assertThat(cell.date()).isEqualTo(DEC_3);
                    assertThat(cell.origin()).isEqualTo(AssignmentOrigin.MANUAL);
                });
        RosterSolveRun again =
                world.solveRuns.latest(roster.id(), Set.of(SolveKind.FULL)).orElseThrow();
        assertThat(again.id()).as("수락이 같은 트랜잭션에 계산을 싣는다").isNotEqualTo(shortage.id());
        assertThat(again.trigger()).isEqualTo(RunTrigger.ASK_ACCEPTED);
        assertThat(again.status()).isEqualTo(RunStatus.QUEUED);
        assertThat(world.queued).containsExactly(again.id());
        assertThat(world.cards.of(world.owner, world.teamId).cards())
                .singleElement()
                .satisfies(card -> assertThat(card.state()).isEqualTo(RosterCardState.SOLVING));

        world.drainSolves();
        assertThat(world.solveRuns.find(again.id()).orElseThrow().outcome()).isEqualTo(SolveOutcome.FOUND);
        var candidate = world.solveRuns.candidates(again.id()).getFirst();
        assertThat(candidate.cells())
                .anyMatch(cell ->
                        world.isAccount(cell.memberId(), minji) && cell.date().equals(DEC_3));

        world.choose.choose(world.owner, roster.id(), candidate.id(), false);
        assertThat(world.view.get(world.owner, roster.id()).assignments())
                .filteredOn(cell -> cell.date().equals(DEC_3))
                .singleElement()
                .satisfies(cell -> assertThat(cell.origin()).isEqualTo(AssignmentOrigin.MANUAL));
    }

    /** 부족한 날이 둘인데 하나만 풀렸다 — 다시 계산은 풀이기를 돌리지 않고 남은 부족을 다시 적는다. */
    @Test
    void anAcceptedAskWhileChoosingReportsTheShortageThatIsLeft() {
        Roster roster = open();
        for (UUID member : List.of(minji, seoyeon)) {
            world.submit.submit(
                    member,
                    roster.id(),
                    new RequestInput(
                            List.of(
                                    new RequestDay(DEC_3, RequestKind.UNAVAILABLE, null),
                                    new RequestDay(DEC_3.plusDays(1), RequestKind.UNAVAILABLE, null)),
                            null,
                            null));
        }
        world.window.close(world.owner, roster.id());
        RosterAsk ask = world.ask.ask(world.owner, roster.id(), new NewAsk(minji, DEC_3, OPEN, BARISTA));

        world.ask.accept(minji, ask.id());

        RosterSolveRun again =
                world.solveRuns.latest(roster.id(), Set.of(SolveKind.FULL)).orElseThrow();
        assertThat(again.trigger()).isEqualTo(RunTrigger.ASK_ACCEPTED);
        assertThat(again.outcome()).isEqualTo(SolveOutcome.SHORTAGE);
        assertThat(again.shortages()).singleElement().satisfies(left -> assertThat(left.date())
                .isEqualTo(DEC_3.plusDays(1)));
        assertThat(world.queued).isEmpty();
    }

    @Test
    void theOwnerCanCloseEarlyIntoChoosing() {
        Roster roster = open();
        world.requestNotices.clear();

        assertThat(world.window.close(world.owner, roster.id()).status()).isEqualTo(RosterStatus.CHOOSING);
        assertThat(world.window.close(world.owner, roster.id()).status()).isEqualTo(RosterStatus.CHOOSING);

        assertThat(world.solveRuns.all()).as("두 번 눌러도 계산은 하나").hasSize(1);
        assertThat(world.requestNotices).isEmpty();
        assertThat(world.submit.view(minji, roster.id()).open()).isFalse();
        assertThat(world.cards.of(world.owner, world.teamId).cards())
                .singleElement()
                .satisfies(card -> assertThat(card.state()).isEqualTo(RosterCardState.SOLVING));
    }

    // ---- 다듬기의 신청 ----

    @Test
    void anUnavailableDayCannotBePaintedEvenByForce() {
        Roster roster = open();
        world.submit.submit(
                minji,
                roster.id(),
                new RequestInput(List.of(new RequestDay(DEC_3, RequestKind.UNAVAILABLE, null)), null, null));
        closeIntoEditing(roster);

        for (boolean forced : List.of(false, true)) {
            assertThatThrownBy(() ->
                            world.assign.replaceDays(world.owner, roster.id(), List.of(paint(minji, DEC_3, forced))))
                    .as("forced=%s", forced)
                    .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                            .isEqualTo(Reason.MEMBER_UNAVAILABLE));
        }
        assertThat(world.view.get(world.owner, roster.id()).assignments()).isEmpty();
        assertThat(world.assign
                        .replaceDays(world.owner, roster.id(), List.of(paint(minji, DEC_3.plusDays(1), true)))
                        .violations())
                .as("다른 날은 그대로 칠한다")
                .noneMatch(violation -> violation.kind() == ViolationKind.UNAVAILABLE);
    }

    // ---- 물어보기 ----

    @Test
    void anAcceptedAskFillsTheCellAndDropsThatUnavailableDay() {
        Roster roster = editingWithUnavailable();

        RosterAsk ask = world.ask.ask(world.owner, roster.id(), new NewAsk(minji, DEC_3, OPEN, BARISTA));
        RosterAsk again = world.ask.ask(world.owner, roster.id(), new NewAsk(minji, DEC_3, OPEN, BARISTA));
        assertThat(again.id()).as("같은 칸에 대기 중인 물어보기는 하나").isEqualTo(ask.id());
        assertThat(world.ask.view(minji, ask.id()).roster().id()).isEqualTo(roster.id());

        RosterAsk accepted = world.ask.accept(minji, ask.id());

        assertThat(accepted.status()).isEqualTo(AskStatus.ACCEPTED);
        assertThat(world.view.get(world.owner, roster.id()).assignments())
                .contains(RosterAssignment.manual(world.member(roster.id(), minji), DEC_3, OPEN, BARISTA));
        assertThat(world.submit.view(minji, roster.id()).request().days())
                .noneMatch(day -> day.kind() == RequestKind.UNAVAILABLE);
        assertThat(world.requestNotices).containsExactly("asked:" + minji, "ACCEPTED:" + minji);
        assertThat(world.solveRuns
                        .latest(roster.id(), Set.of(SolveKind.FULL))
                        .orElseThrow()
                        .trigger())
                .as("다듬기에서는 칸만 넣는다 — 다시 계산하지 않는다")
                .isEqualTo(RunTrigger.REQUESTS_CLOSED);
        assertThatThrownBy(() -> world.ask.accept(minji, ask.id()))
                .isInstanceOfSatisfying(RosterStateException.class, e -> assertThat(e.reason())
                        .isEqualTo(RosterStateException.Reason.ASK_CLOSED));
        assertThatThrownBy(() -> world.ask.decline(minji, ask.id()))
                .isInstanceOfSatisfying(RosterStateException.class, e -> assertThat(e.reason())
                        .isEqualTo(RosterStateException.Reason.ASK_CLOSED));
        assertThat(world.requestNotices).hasSize(2);
    }

    @Test
    void aDeclinedAskLeavesTheTableAndOnlyTheAskedMemberAnswers() {
        Roster roster = editingWithUnavailable();
        RosterAsk ask = world.ask.ask(world.owner, roster.id(), new NewAsk(minji, DEC_3, OPEN, BARISTA));

        assertThatThrownBy(() -> world.ask.accept(seoyeon, ask.id())).isInstanceOf(RosterAskNotFoundException.class);
        assertThatThrownBy(() -> world.ask.view(world.owner, ask.id())).isInstanceOf(RosterAskNotFoundException.class);
        assertThat(world.ask.decline(minji, ask.id()).status()).isEqualTo(AskStatus.DECLINED);

        assertThat(world.view.get(world.owner, roster.id()).assignments()).isEmpty();
        assertThat(world.ask.list(world.owner, roster.id()))
                .singleElement()
                .satisfies(found -> assertThat(found.status()).isEqualTo(AskStatus.DECLINED));
        assertThat(world.requestNotices).containsExactly("asked:" + minji, "DECLINED:" + minji);
    }

    @Test
    void askingChecksTheStateTheMemberAndTheCell() {
        Roster requesting = open();
        assertThatThrownBy(() -> world.ask.ask(world.owner, requesting.id(), new NewAsk(minji, DEC_3, OPEN, BARISTA)))
                .isInstanceOfSatisfying(RosterStateException.class, e -> assertThat(e.reason())
                        .isEqualTo(RosterStateException.Reason.NOT_EDITING));
        closeIntoEditing(requesting);

        assertRefusedAsk(requesting, new NewAsk(outsider, DEC_3, OPEN, BARISTA), Reason.NOT_ROSTER_MEMBER);
        assertRefusedAsk(
                requesting, new NewAsk(minji, LocalDate.of(2026, 12, 20), OPEN, BARISTA), Reason.DATE_OUTSIDE_PERIOD);
        assertRefusedAsk(requesting, new NewAsk(minji, DEC_3, "nope", BARISTA), Reason.UNKNOWN_SHIFT);
        assertRefusedAsk(requesting, new NewAsk(minji, DEC_3, OPEN, "nope"), Reason.UNKNOWN_POSITION);
        assertThatThrownBy(() -> world.ask.ask(minji, requesting.id(), new NewAsk(seoyeon, DEC_3, OPEN, BARISTA)))
                .isInstanceOf(FixedRosterTeams.NotOwner.class);
    }

    @Test
    void anAskToSomeoneTakenOffTheRosterClosesWhenAnswered() {
        Roster roster = editingWithUnavailable();
        RosterAsk ask = world.ask.ask(world.owner, roster.id(), new NewAsk(minji, DEC_3, OPEN, BARISTA));
        world.members.remove(world.owner, roster.id(), minji);

        assertThatThrownBy(() -> world.ask.accept(minji, ask.id()))
                .isInstanceOfSatisfying(RosterStateException.class, e -> assertThat(e.reason())
                        .isEqualTo(RosterStateException.Reason.ASK_CLOSED));

        assertThat(world.asks.find(ask.id()).orElseThrow().status()).isEqualTo(AskStatus.CANCELLED);
        assertThat(world.view.get(world.owner, roster.id()).assignments()).isEmpty();
    }

    // ---- 카드·내 근무 ----

    @Test
    void requestingCardsShowTheDeadlineAndWhoHasSent() {
        Roster roster = open();
        world.submit.submit(minji, roster.id(), new RequestInput(List.of(), null, null));

        RosterCard owner = world.cards.of(world.owner, world.teamId).cards().getFirst();
        RosterCard mine = world.cards.of(minji, world.teamId).cards().getFirst();
        RosterCard late = world.cards.of(seoyeon, world.teamId).cards().getFirst();

        assertThat(owner.state()).isEqualTo(RosterCardState.REQUESTING);
        assertThat(owner.submittedCount()).isEqualTo(1);
        assertThat(owner.memberCount()).isEqualTo(2);
        assertThat(owner.requestDeadline()).isEqualTo(DEADLINE);
        assertThat(mine.state()).isEqualTo(RosterCardState.REQUESTING);
        assertThat(mine.requestDeadline()).isEqualTo(DEADLINE);
        assertThat(mine.mySubmittedAt()).isEqualTo(RosterWorld.NOW);
        assertThat(mine.submittedCount()).as("멤버는 남의 신청 수를 보지 않는다").isNull();
        assertThat(late.mySubmittedAt()).isNull();
        assertThat(world.cards.of(outsider, world.teamId).cards()).isEmpty();
    }

    @Test
    void mySummaryTellsWhichRequestsWereNotMet() {
        Roster roster = open();
        world.submit.submit(
                minji,
                roster.id(),
                new RequestInput(
                        List.of(
                                new RequestDay(RosterWorld.DEC_1, RequestKind.OFF_WISH, null),
                                new RequestDay(DEC_3, RequestKind.SHIFT_WISH, CLOSE)),
                        null,
                        null));
        closeIntoEditing(roster);
        world.assign.replaceDays(
                world.owner,
                roster.id(),
                RosterWorld.DEC_1
                        .datesUntil(RosterWorld.DEC_1.plusDays(14))
                        .map(date -> new DayChange(
                                date.getDayOfMonth() % 2 == 1 ? minji : seoyeon,
                                date,
                                List.of(new DayChange.ShiftChoice(OPEN, BARISTA, false))))
                        .toList());
        int open = world.check.warnings(world.owner, roster.id()).openWarnings();
        world.publish.publish(world.owner, roster.id(), null, open);

        var summary = world.published.mine(minji, roster.id());

        assertThat(summary.requestsTotal()).isEqualTo(2);
        assertThat(summary.requestsMet()).isZero();
        assertThat(summary.unmet())
                .extracting(unmet -> unmet.kind())
                .containsExactly(RequestKind.OFF_WISH, RequestKind.SHIFT_WISH);
        assertThat(world.published.mine(seoyeon, roster.id()).requestsTotal()).isZero();
    }

    private Roster create() {
        return world.create.create(
                world.owner,
                world.teamId,
                world.requestsRoster(
                        world.light.id(), 14, DEADLINE, List.of(world.barista(minji), world.barista(seoyeon))));
    }

    private Roster open() {
        Roster roster = create();
        world.window.open(world.owner, roster.id());
        return roster;
    }

    /** 신청을 닫고 다듬기로 둔다 — 대안 고르기는 계산 시험이 본다. */
    private void closeIntoEditing(Roster roster) {
        world.window.close(world.owner, roster.id());
        world.seedEditing(roster);
    }

    /** 민지가 12월 3일 "안 돼요"를 내고 마감된 근무표(다듬기). */
    private Roster editingWithUnavailable() {
        Roster roster = open();
        world.submit.submit(
                minji,
                roster.id(),
                new RequestInput(List.of(new RequestDay(DEC_3, RequestKind.UNAVAILABLE, null)), null, null));
        closeIntoEditing(roster);
        world.requestNotices.clear();
        return roster;
    }

    private void assertRefused(Roster roster, List<RequestDay> days, Integer desired, String note, Reason reason) {
        assertThatThrownBy(() -> world.submit.submit(minji, roster.id(), new RequestInput(days, desired, note)))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(reason));
    }

    private void assertRefusedAsk(Roster roster, NewAsk input, Reason reason) {
        assertThatThrownBy(() -> world.ask.ask(world.owner, roster.id(), input))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(reason));
    }

    private static List<RequestDay> days(int count, RequestKind kind) {
        return RosterWorld.DEC_1
                .datesUntil(RosterWorld.DEC_1.plusDays(count))
                .map(date -> new RequestDay(date, kind, null))
                .toList();
    }

    private static DayChange paint(UUID userId, LocalDate date, boolean forced) {
        return new DayChange(userId, date, List.of(new DayChange.ShiftChoice(OPEN, BARISTA, forced)));
    }

    private static NewRoster withTimezone(NewRoster input, String timezone) {
        return new NewRoster(
                input.title(),
                input.startDate(),
                input.endDate(),
                input.mode(),
                input.templateId(),
                input.requestDeadline(),
                input.members(),
                input.dayDemands(),
                input.location(),
                input.notes(),
                input.reminderMinutesBefore(),
                timezone);
    }
}
