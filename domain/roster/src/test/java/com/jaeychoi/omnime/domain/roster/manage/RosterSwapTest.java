package com.jaeychoi.omnime.domain.roster.manage;

import static com.jaeychoi.omnime.domain.roster.RosterFixtures.BARISTA;
import static com.jaeychoi.omnime.domain.roster.RosterFixtures.CASHIER;
import static com.jaeychoi.omnime.domain.roster.RosterFixtures.CLOSE;
import static com.jaeychoi.omnime.domain.roster.RosterFixtures.OPEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.roster.CellKey;
import com.jaeychoi.omnime.domain.roster.FixedRosterTeams;
import com.jaeychoi.omnime.domain.roster.LinkedCell;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterStateException;
import com.jaeychoi.omnime.domain.roster.check.CellChange;
import com.jaeychoi.omnime.domain.roster.check.ViolationKind;
import com.jaeychoi.omnime.domain.roster.request.MemberRequest;
import com.jaeychoi.omnime.domain.roster.request.RequestDay;
import com.jaeychoi.omnime.domain.roster.request.RequestKind;
import com.jaeychoi.omnime.domain.roster.rules.Condition;
import com.jaeychoi.omnime.domain.roster.rules.ConditionType;
import com.jaeychoi.omnime.domain.roster.rules.Demand;
import com.jaeychoi.omnime.domain.roster.rules.HolidayMode;
import com.jaeychoi.omnime.domain.roster.rules.Position;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;
import com.jaeychoi.omnime.domain.roster.rules.SwapRules;
import com.jaeychoi.omnime.domain.roster.swap.InvalidRosterSwapException;
import com.jaeychoi.omnime.domain.roster.swap.PublishedSwaps;
import com.jaeychoi.omnime.domain.roster.swap.RequestRosterSwap.NewSwap;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwapBreaksConditionsException;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwapNotFoundException;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwapStateException;
import com.jaeychoi.omnime.domain.roster.swap.SwapCandidate;
import com.jaeychoi.omnime.domain.roster.swap.SwapCandidates;
import com.jaeychoi.omnime.domain.roster.swap.SwapInvitee;
import com.jaeychoi.omnime.domain.roster.swap.SwapKind;
import com.jaeychoi.omnime.domain.roster.swap.SwapStatus;
import com.jaeychoi.omnime.domain.roster.swap.SwapView;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplate;
import com.jaeychoi.omnime.domain.roster.view.RosterCard;

/**
 * 근무 바꾸기(근무 바꾸기 서버 설계 1~4절, 화면 기획 5절) — 후보, 맞교환·넘기기 요청, 수락·거절·취소, 모임장의 승인·거절, 게시 길로 반영,
 * STALE·마감, 보는 범위. 12월 1~14일 근무표(서울)에 오픈 07~15 · 마감 15~23, 반드시: 최대 연속 3일 · 휴식 11시간 · 하루 한 근무.
 *
 * <pre>
 *            9    10   11   12   13   14
 * 민지(B)                   D
 * 서연(B·C)                 E         D
 * 도윤(B)              E         D          ← 11일 마감 뒤 12일 오픈이면 휴식 8시간
 * 지훈(C)                   E(캐셔)
 * 하은(B)    D    D    D                    ← 12일 오픈을 맡으면 연속 4일
 * 준호(B)                                   ← 그날 쉰다 · 조건 지킴
 * 유나(C)                                   ← 바리스타 아님
 * 소라(B)                                   ← 12일 "안 돼요"
 * 차단(B)                                   ← 민지와 차단 관계
 * </pre>
 */
class RosterSwapTest {

    private static final String SEOUL = "Asia/Seoul";
    private static final LocalDate DEC_9 = RosterWorld.DEC_1.plusDays(8);
    private static final LocalDate DEC_10 = RosterWorld.DEC_1.plusDays(9);
    private static final LocalDate DEC_11 = RosterWorld.DEC_1.plusDays(10);
    private static final LocalDate DEC_12 = RosterWorld.DEC_1.plusDays(11);
    private static final LocalDate DEC_13 = RosterWorld.DEC_1.plusDays(12);
    private static final LocalDate DEC_14 = RosterWorld.DEC_1.plusDays(13);
    /** 12월 12일 07:00(서울) − 24시간. */
    private static final Instant DEC_12_DEADLINE = Instant.parse("2026-12-10T22:00:00Z");

    private final RosterWorld world = new RosterWorld();
    private final UUID minji = world.people.get(0);
    private final UUID seoyeon = world.people.get(1);
    private final UUID doyun = world.people.get(2);
    private final UUID jihoon = world.people.get(3);
    private final UUID haeun = world.people.get(4);
    private final UUID junho = world.people.get(5);
    private final UUID yuna = world.people.get(6);
    private final UUID sora = world.people.get(7);
    private final UUID blockedOne = world.people.get(8);
    private final UUID outsider = world.people.get(9);

    // ---- 후보 ----

    @Test
    void giveCandidatesAreOffThatDayWithReasonsAndNumbersAndNoBlockedPeople() {
        Roster roster = published(SwapRules.DEFAULT);

        SwapCandidates found = world.requestSwap.candidates(minji, roster.id(), DEC_12, OPEN, SwapKind.GIVE);

        assertThat(found.deadline()).isEqualTo(DEC_12_DEADLINE);
        assertThat(found.candidates())
                .extracting(SwapCandidate::userId)
                .as("그날 근무가 있는 서연·지훈은 맞교환 후보, 차단 관계는 아예 없다")
                .doesNotContain(minji, seoyeon, jihoon, blockedOne)
                .contains(doyun, haeun, junho, yuna, sora);
        assertThat(found.candidates().getFirst().userId()).isEqualTo(junho);
        assertThat(candidate(found, junho).selectable()).isTrue();
        assertThat(candidate(found, junho).load().workDays()).isEqualTo(1);
        assertThat(candidate(found, junho).load().consecutiveDays()).isEqualTo(1);
        assertThat(candidate(found, doyun).reason()).isEqualTo(SwapCandidate.Reason.BREAKS_CONDITIONS);
        assertThat(candidate(found, doyun).violations()).singleElement().satisfies(violation -> {
            assertThat(violation.kind()).isEqualTo(ViolationKind.MIN_REST_HOURS);
            assertThat(violation.limit()).isEqualTo(11);
            assertThat(violation.actual()).isEqualTo(8);
        });
        assertThat(candidate(found, haeun).violations()).singleElement().satisfies(violation -> {
            assertThat(violation.kind()).isEqualTo(ViolationKind.MAX_CONSECUTIVE_DAYS);
            assertThat(violation.actual()).isEqualTo(4);
        });
        assertThat(candidate(found, haeun).load().consecutiveDays()).isEqualTo(4);
        assertThat(candidate(found, yuna).reason()).isEqualTo(SwapCandidate.Reason.POSITION_NOT_ALLOWED);
        assertThat(candidate(found, sora).reason()).isEqualTo(SwapCandidate.Reason.UNAVAILABLE);
        assertThat(found.candidates())
                .extracting(SwapCandidate::selectable)
                .as("고를 수 있는 것 먼저, 그 안에서 근무 수가 적은 사람부터")
                .containsExactly(true, true, false, false, false, false);
        assertThat(found.candidates().get(1).userId()).isEqualTo(world.owner);
    }

    @Test
    void swapCandidatesNeedBothPositionsAndBothPeopleWithinConditions() {
        Roster roster = published(SwapRules.DEFAULT);

        SwapCandidates found = world.requestSwap.candidates(minji, roster.id(), DEC_12, OPEN, SwapKind.SWAP);

        assertThat(to(found, seoyeon, DEC_12, CLOSE).selectable()).isTrue();
        assertThat(to(found, seoyeon, DEC_14, OPEN).reason())
                .as("서연은 12일 마감에 오픈까지 — 하루 한 근무")
                .isEqualTo(SwapCandidate.Reason.BREAKS_CONDITIONS);
        assertThat(to(found, seoyeon, DEC_14, OPEN).violations())
                .extracting(violation -> violation.kind())
                .contains(ViolationKind.ONE_SHIFT_PER_DAY);
        assertThat(to(found, jihoon, DEC_12, CLOSE).reason())
                .as("민지는 캐셔를 할 수 없다")
                .isEqualTo(SwapCandidate.Reason.POSITION_NOT_ALLOWED);
        assertThat(to(found, doyun, DEC_13, OPEN).reason()).isEqualTo(SwapCandidate.Reason.BREAKS_CONDITIONS);
        assertThat(to(found, haeun, DEC_9, OPEN).selectable()).isTrue();
        assertThat(found.candidates()).noneMatch(candidate -> candidate.userId().equals(blockedOne));
    }

    @Test
    void candidatesAndRequestsAreOnlyForMyOwnPublishedShiftWhileSwappingIsOn() {
        Roster roster = published(SwapRules.DEFAULT);
        Roster off = published(new SwapRules(false, true, 24));

        assertInvalid(
                () -> world.requestSwap.candidates(minji, roster.id(), DEC_12, CLOSE, SwapKind.GIVE),
                InvalidRosterSwapException.Reason.CELL_NOT_FOUND);
        assertThatThrownBy(() -> world.requestSwap.candidates(outsider, roster.id(), DEC_12, OPEN, SwapKind.GIVE))
                .isInstanceOf(RosterNotFoundException.class);
        assertState(
                () -> world.requestSwap.candidates(minji, off.id(), DEC_12, OPEN, SwapKind.GIVE),
                RosterSwapStateException.Reason.DISABLED);
        assertState(() -> give(off, minji, DEC_12, OPEN, junho), RosterSwapStateException.Reason.DISABLED);
    }

    // ---- 요청 ----

    @Test
    void theServerRechecksEveryRequestAgainstThePublishedRoster() {
        Roster roster = published(SwapRules.DEFAULT);

        assertInvalid(() -> give(roster, minji, DEC_12, OPEN, minji), InvalidRosterSwapException.Reason.INVALID_TARGET);
        assertInvalid(
                () -> give(roster, minji, DEC_12, OPEN, blockedOne), InvalidRosterSwapException.Reason.INVALID_TARGET);
        assertInvalid(
                () -> give(roster, minji, DEC_12, OPEN, outsider), InvalidRosterSwapException.Reason.INVALID_TARGET);
        assertInvalid(
                () -> give(roster, minji, DEC_12, OPEN, seoyeon),
                InvalidRosterSwapException.Reason.TARGET_WORKS_THAT_DAY);
        assertInvalid(
                () -> give(roster, minji, DEC_12, OPEN, yuna), InvalidRosterSwapException.Reason.POSITION_NOT_ALLOWED);
        assertInvalid(
                () -> give(roster, minji, DEC_12, OPEN, sora), InvalidRosterSwapException.Reason.MEMBER_UNAVAILABLE);
        assertInvalid(
                () -> swap(roster, minji, DEC_12, OPEN, jihoon, DEC_12, CLOSE),
                InvalidRosterSwapException.Reason.POSITION_NOT_ALLOWED);
        assertInvalid(
                () -> swap(roster, minji, DEC_12, OPEN, seoyeon, DEC_13, CLOSE),
                InvalidRosterSwapException.Reason.CELL_NOT_FOUND);
        assertInvalid(
                () -> world.requestSwap.request(
                        minji, roster.id(), new NewSwap(null, DEC_12, OPEN, junho, null, null, null)),
                InvalidRosterSwapException.Reason.INVALID_KIND);
        assertInvalid(
                () -> world.requestSwap.request(
                        minji,
                        roster.id(),
                        new NewSwap(SwapKind.GIVE, DEC_12, OPEN, junho, null, null, "가".repeat(201))),
                InvalidRosterSwapException.Reason.MESSAGE_TOO_LONG);
        assertThatThrownBy(() -> give(roster, minji, DEC_12, OPEN, doyun))
                .isInstanceOfSatisfying(
                        RosterSwapBreaksConditionsException.class, breaks -> assertThat(breaks.violations())
                                .extracting(violation -> violation.kind())
                                .containsExactly(ViolationKind.MIN_REST_HOURS));
        assertThat(world.swaps.open(roster.id())).isEmpty();
    }

    @Test
    void aShiftHasOneOpenRequestAtATimeOnEitherSide() {
        Roster roster = published(SwapRules.DEFAULT);
        RosterSwap first = swap(roster, minji, DEC_12, OPEN, seoyeon, DEC_12, CLOSE);

        assertState(() -> give(roster, minji, DEC_12, OPEN, junho), RosterSwapStateException.Reason.SHIFT_BUSY);
        assertState(
                () -> swap(roster, haeun, DEC_9, OPEN, seoyeon, DEC_12, CLOSE),
                RosterSwapStateException.Reason.SHIFT_BUSY);
        assertState(
                () -> world.requestSwap.candidates(minji, roster.id(), DEC_12, OPEN, SwapKind.GIVE),
                RosterSwapStateException.Reason.SHIFT_BUSY);
        assertThat(to(
                                world.requestSwap.candidates(haeun, roster.id(), DEC_9, OPEN, SwapKind.SWAP),
                                seoyeon,
                                DEC_12,
                                CLOSE)
                        .reason())
                .isEqualTo(SwapCandidate.Reason.SHIFT_BUSY);

        world.answerSwap.decline(seoyeon, first.id());

        assertThat(give(roster, minji, DEC_12, OPEN, junho).status()).isEqualTo(SwapStatus.PENDING_ACCEPT);
    }

    @Test
    void requestsCloseAtTheDeadlineBeforeTheEarliestShift() {
        Roster roster = published(SwapRules.DEFAULT);
        RosterSwap open = give(roster, minji, DEC_12, OPEN, junho);
        assertThat(open.deadline()).isEqualTo(DEC_12_DEADLINE);

        world.clock.set(DEC_12_DEADLINE);

        assertState(() -> give(roster, haeun, DEC_11, OPEN, junho), RosterSwapStateException.Reason.EXPIRED);
        assertState(
                () -> world.requestSwap.candidates(minji, roster.id(), DEC_12, OPEN, SwapKind.GIVE),
                RosterSwapStateException.Reason.EXPIRED);
        assertState(() -> world.answerSwap.accept(junho, open.id()), RosterSwapStateException.Reason.EXPIRED);
        assertThat(world.swaps.find(open.id()).orElseThrow().status())
                .as("닫힘은 남는다")
                .isEqualTo(SwapStatus.EXPIRED);
        assertThat(published(roster, minji, DEC_12)).isPresent();
    }

    // ---- 상태 기계와 반영 ----

    @Test
    void aSwapWaitsForTheOwnerThenRepublishesOnlyTheTwoCells() {
        Roster roster = published(SwapRules.DEFAULT);
        int revision = world.rosters.find(roster.id()).orElseThrow().publishedRevision();
        Map<UUID, ?> calendarBefore = Map.copyOf(world.calendar.live);
        UUID minjisSchedule = scheduleOf(roster, minji, DEC_12, OPEN);
        UUID doyunsSchedule = scheduleOf(roster, doyun, DEC_13, OPEN);

        RosterSwap swap = swap(roster, minji, DEC_12, OPEN, seoyeon, DEC_12, CLOSE);
        RosterSwap accepted = world.answerSwap.accept(seoyeon, swap.id());

        assertThat(accepted.status()).isEqualTo(SwapStatus.PENDING_APPROVAL);
        assertThat(world.viewSwaps.list(world.owner, roster.id(), Set.of(SwapStatus.PENDING_APPROVAL)))
                .extracting(view -> view.swap().id())
                .containsExactly(swap.id());
        assertThat(ownerCard(roster).pendingSwapApprovals()).isEqualTo(1);
        assertThat(world.rosters.find(roster.id()).orElseThrow().publishedRevision())
                .as("승인 전에는 그대로")
                .isEqualTo(revision);

        RosterSwap applied = world.answerSwap.approve(world.owner, swap.id(), false);

        assertThat(applied.status()).isEqualTo(SwapStatus.APPLIED);
        assertThat(applied.forced()).isFalse();
        assertThat(applied.appliedRevision()).isEqualTo(revision + 1);
        assertThat(world.rosters.find(roster.id()).orElseThrow().publishedRevision())
                .isEqualTo(revision + 1);
        assertThat(published(roster, minji, DEC_12))
                .map(RosterAssignment::shiftId)
                .contains(CLOSE);
        assertThat(published(roster, seoyeon, DEC_12))
                .map(RosterAssignment::shiftId)
                .contains(OPEN);
        assertThat(world.calendar.live).as("민지의 오픈 일정은 지웠다").doesNotContainKey(minjisSchedule);
        assertThat(world.calendar.live).as("다른 사람 일정은 그대로").containsKey(doyunsSchedule);
        assertThat(world.calendar.live.get(doyunsSchedule)).isEqualTo(calendarBefore.get(doyunsSchedule));
        assertThat(world.calendar.of(minji))
                .extracting(entry -> entry.startAt().toLocalTime())
                .containsExactly(LocalTime.of(15, 0));
        assertThat(world.calendar.of(seoyeon))
                .extracting(entry ->
                        entry.startAt().toLocalDate() + " " + entry.startAt().toLocalTime())
                .containsExactlyInAnyOrder("2026-12-12 07:00", "2026-12-14 07:00");
        assertThat(world.calendar.live.size()).isEqualTo(calendarBefore.size());
        assertThat(world.swaps.swappedCells(roster.id()))
                .containsOnlyKeys(
                        new CellKey(world.member(roster.id(), minji), DEC_12, CLOSE),
                        new CellKey(world.member(roster.id(), seoyeon), DEC_12, OPEN));
        assertThat(world.view.get(world.owner, roster.id()).assignments())
                .as("초안에도 같은 칸이 들어간다")
                .contains(RosterAssignment.manual(world.member(roster.id(), minji), DEC_12, CLOSE, BARISTA))
                .contains(RosterAssignment.manual(world.member(roster.id(), seoyeon), DEC_12, OPEN, BARISTA));
        assertThat(applied.draftKept()).isFalse();
        assertThat(ownerCard(roster).pendingSwapApprovals()).isZero();
        assertThat(world.swapNotices)
                .containsExactly("requested:PENDING_ACCEPT", "approval:PENDING_APPROVAL", "applied:APPLIED");

        world.publish.publish(world.owner, roster.id(), SEOUL, openWarnings(roster));

        assertThat(world.swaps.swappedCells(roster.id()))
                .as("모임장이 다시 게시해도 그대로인 칸의 \"바뀐 칸\"은 남는다")
                .containsOnlyKeys(
                        new CellKey(world.member(roster.id(), minji), DEC_12, CLOSE),
                        new CellKey(world.member(roster.id(), seoyeon), DEC_12, OPEN));
    }

    @Test
    void withoutOwnerApprovalAcceptingAppliesAtOnce() {
        Roster roster = published(new SwapRules(true, false, 24));
        RosterSwap give = give(roster, minji, DEC_12, OPEN, junho);
        assertThat(give.ownerApproval()).isFalse();

        RosterSwap applied = world.answerSwap.accept(junho, give.id());

        assertThat(applied.status()).isEqualTo(SwapStatus.APPLIED);
        assertThat(applied.acceptedAt()).isNotNull();
        assertThat(published(roster, minji, DEC_12)).isEmpty();
        assertThat(published(roster, junho, DEC_12))
                .map(RosterAssignment::positionId)
                .contains(BARISTA);
        assertThat(world.calendar.of(junho)).hasSize(1);
    }

    @Test
    void whenTheOwnerIsOneOfTheTwoAcceptingSkipsApproval() {
        Roster roster = published(SwapRules.DEFAULT);
        RosterSwap toOwner = give(roster, minji, DEC_12, OPEN, world.owner);

        assertThat(world.answerSwap.accept(world.owner, toOwner.id()).status()).isEqualTo(SwapStatus.APPLIED);
        assertThat(published(roster, world.owner, DEC_12)).isPresent();
    }

    @Test
    void membersCannotAcceptABreakingSwapButTheOwnerCanForceIt() {
        Roster roster = published(SwapRules.DEFAULT);
        RosterSwap give = give(roster, minji, DEC_12, OPEN, junho);
        world.answerSwap.accept(junho, give.id());
        RosterSwap other = swap(roster, haeun, DEC_9, OPEN, seoyeon, DEC_14, OPEN);
        // 그사이 모임장이 준호에게 11일 마감, 하은에게 13일 마감을 넣어 게시했다 — 걸린 칸은 그대로지만 받을 오픈 앞의 휴식이 8시간이다.
        paintAndPublish(roster, junho, DEC_11, CLOSE, BARISTA);
        paintAndPublish(roster, haeun, DEC_13, CLOSE, BARISTA);

        assertThatThrownBy(() -> world.answerSwap.accept(seoyeon, other.id()))
                .isInstanceOf(RosterSwapBreaksConditionsException.class);
        assertThat(world.swaps.find(other.id()).orElseThrow().status()).isEqualTo(SwapStatus.PENDING_ACCEPT);
        assertThatThrownBy(() -> world.answerSwap.approve(world.owner, give.id(), false))
                .isInstanceOfSatisfying(
                        RosterSwapBreaksConditionsException.class, breaks -> assertThat(breaks.violations())
                                .extracting(violation -> violation.kind())
                                .containsExactly(ViolationKind.MIN_REST_HOURS));
        assertThat(world.viewSwaps.get(world.owner, give.id()).check().violations())
                .hasSize(1);

        RosterSwap forced = world.answerSwap.approve(world.owner, give.id(), true);

        assertThat(forced.status()).isEqualTo(SwapStatus.APPLIED);
        assertThat(forced.forced()).isTrue();
        assertThat(published(roster, junho, DEC_12))
                .map(RosterAssignment::forced)
                .contains(true);
    }

    @Test
    void forcedIsIgnoredWhenNothingBreaks() {
        Roster roster = published(SwapRules.DEFAULT);
        RosterSwap give = give(roster, minji, DEC_12, OPEN, junho);
        world.answerSwap.accept(junho, give.id());

        RosterSwap applied = world.answerSwap.approve(world.owner, give.id(), true);

        assertThat(applied.forced()).isFalse();
        assertThat(published(roster, junho, DEC_12))
                .map(RosterAssignment::forced)
                .contains(false);
    }

    @Test
    void theOwnerCanRejectAndClosedRequestsAreKept() {
        Roster roster = published(SwapRules.DEFAULT);
        RosterSwap give = give(roster, minji, DEC_12, OPEN, junho);
        world.answerSwap.accept(junho, give.id());

        RosterSwap rejected = world.answerSwap.reject(world.owner, give.id());

        assertThat(rejected.status()).isEqualTo(SwapStatus.REJECTED);
        assertThat(rejected.decidedBy()).isEqualTo(world.owner);
        assertThat(published(roster, minji, DEC_12)).isPresent();
        assertThat(world.viewSwaps.list(world.owner, roster.id(), Set.of()))
                .extracting(view -> view.swap().status())
                .containsExactly(SwapStatus.REJECTED);
    }

    @Test
    void whoCanDoWhatAtEachStep() {
        Roster roster = published(SwapRules.DEFAULT);
        RosterSwap give = give(roster, minji, DEC_12, OPEN, junho);

        assertNotFound(() -> world.viewSwaps.get(haeun, give.id()));
        assertNotFound(() -> world.answerSwap.accept(haeun, give.id()));
        assertNotFound(() -> world.answerSwap.cancel(haeun, give.id()));
        assertNotFound(() -> world.viewSwaps.get(outsider, give.id()));
        assertThatThrownBy(() -> world.viewSwaps.get(UUID.randomUUID(), give.id()))
                .as("모임 밖")
                .isInstanceOf(FixedRosterTeams.NotMember.class);
        assertNotAllowed(() -> world.answerSwap.accept(minji, give.id()), SwapStatus.PENDING_ACCEPT);
        assertNotAllowed(() -> world.answerSwap.accept(world.owner, give.id()), SwapStatus.PENDING_ACCEPT);
        assertNotAllowed(() -> world.answerSwap.cancel(junho, give.id()), SwapStatus.PENDING_ACCEPT);
        assertNotAllowed(() -> world.answerSwap.approve(world.owner, give.id(), false), SwapStatus.PENDING_ACCEPT);
        assertThatThrownBy(() -> world.answerSwap.approve(minji, give.id(), false))
                .isInstanceOf(FixedRosterTeams.NotOwner.class);
        assertThat(world.viewSwaps.get(world.owner, give.id()).viewerIsOwner()).isTrue();

        world.answerSwap.accept(junho, give.id());

        assertNotAllowed(() -> world.answerSwap.accept(junho, give.id()), SwapStatus.PENDING_APPROVAL);
        assertNotAllowed(() -> world.answerSwap.decline(junho, give.id()), SwapStatus.PENDING_APPROVAL);
        assertThatThrownBy(() -> world.answerSwap.reject(junho, give.id()))
                .isInstanceOf(FixedRosterTeams.NotOwner.class);
        assertThat(world.answerSwap.cancel(junho, give.id()).status())
                .as("수락한 상대도 승인 전에는 취소할 수 있다")
                .isEqualTo(SwapStatus.CANCELLED);
        assertNotAllowed(() -> world.answerSwap.cancel(minji, give.id()), SwapStatus.CANCELLED);
        assertNotAllowed(() -> world.answerSwap.approve(world.owner, give.id(), false), SwapStatus.CANCELLED);

        RosterSwap again = give(roster, minji, DEC_12, OPEN, junho);
        assertThat(world.answerSwap.cancel(minji, again.id()).status()).isEqualTo(SwapStatus.CANCELLED);
        RosterSwap third = give(roster, minji, DEC_12, OPEN, junho);
        assertThat(world.answerSwap.decline(junho, third.id()).status()).isEqualTo(SwapStatus.DECLINED);
    }

    // ---- 끝난 모임 · 근무표에서 빠진 사람 · 잠근 뒤 다시 보기 ----

    @Test
    void anEndedTeamKeepsReadsButRefusesEveryMemberWrite() {
        Roster roster = published(SwapRules.DEFAULT);
        RosterSwap give = give(roster, minji, DEC_12, OPEN, junho);

        world.teams.end(world.teamId);

        assertThat(world.viewSwaps.get(junho, give.id()).swap().status())
                .as("보기는 그대로")
                .isEqualTo(SwapStatus.PENDING_ACCEPT);
        assertThat(world.requestSwap
                        .candidates(seoyeon, roster.id(), DEC_14, OPEN, SwapKind.GIVE)
                        .candidates())
                .isNotEmpty();
        assertEnded(() -> give(roster, seoyeon, DEC_14, OPEN, junho));
        assertEnded(() -> world.requestSwap.alertOwner(minji, roster.id(), DEC_12, OPEN));
        assertEnded(() -> world.answerSwap.accept(junho, give.id()));
        assertEnded(() -> world.answerSwap.decline(junho, give.id()));
        assertEnded(() -> world.answerSwap.cancel(minji, give.id()));
        assertEnded(() -> world.answerSwap.approve(world.owner, give.id(), false));
        assertThat(world.swaps.find(give.id()).orElseThrow().status()).isEqualTo(SwapStatus.PENDING_ACCEPT);
        assertNotFound(() -> world.answerSwap.accept(haeun, give.id()));
    }

    @Test
    void aMemberRemovedFromTheRosterLosesTheSwapsTheyWereIn() {
        Roster roster = published(SwapRules.DEFAULT);
        RosterSwap give = give(roster, minji, DEC_12, OPEN, junho);

        world.members.remove(world.owner, roster.id(), junho);

        assertNotFound(() -> world.viewSwaps.get(junho, give.id()));
        assertNotFound(() -> world.answerSwap.accept(junho, give.id()));
        assertNotFound(() -> world.answerSwap.cancel(junho, give.id()));
        assertThat(world.viewSwaps.get(minji, give.id()).swap().status())
                .as("남은 사람과 모임장은 본다")
                .isEqualTo(SwapStatus.STALE);
        assertThat(world.viewSwaps.get(world.owner, give.id()).viewerIsOwner()).isTrue();
    }

    @Test
    void aFormerOwnerLosesTheOwnerSeatOnSwapsTheyWereNotIn() {
        Roster roster = published(SwapRules.DEFAULT);
        RosterSwap give = give(roster, minji, DEC_12, OPEN, junho);
        world.answerSwap.accept(junho, give.id());

        handOver(seoyeon);

        assertNotFound(() -> world.viewSwaps.get(world.owner, give.id()));
        assertNotFound(() -> world.answerSwap.approve(world.owner, give.id(), false));
        assertThat(world.answerSwap.approve(seoyeon, give.id(), false).status()).isEqualTo(SwapStatus.APPLIED);
    }

    @Test
    void theOwnerAndTheTeamAreCheckedAgainUnderTheRosterLock() {
        Roster roster = published(SwapRules.DEFAULT);
        RosterSwap give = give(roster, minji, DEC_12, OPEN, junho);
        world.answerSwap.accept(junho, give.id());

        world.rosters.beforeLock = rosterId -> handOver(seoyeon);
        assertThatThrownBy(() -> world.answerSwap.approve(world.owner, give.id(), false))
                .as("잠그는 사이에 모임장이 넘어갔다")
                .isInstanceOf(FixedRosterTeams.NotOwner.class);
        assertThat(world.swaps.find(give.id()).orElseThrow().status()).isEqualTo(SwapStatus.PENDING_APPROVAL);

        world.rosters.beforeLock = rosterId -> {};
        handOver(world.owner);
        world.rosters.beforeLock = rosterId -> world.teams.end(world.teamId);
        List<RosterAssignment> before =
                world.rosters.snapshot(roster.id()).orElseThrow().assignments();
        assertEnded(() ->
                world.assign.replaceDays(world.owner, roster.id(), List.of(paint(junho, DEC_13, CLOSE, BARISTA))));
        assertThat(world.rosters.snapshot(roster.id()).orElseThrow().assignments())
                .as("잠근 뒤 막히면 아무것도 쓰지 않는다")
                .isEqualTo(before);
        assertEnded(() -> world.answerSwap.cancel(minji, give.id()));
        assertThat(world.swaps.find(give.id()).orElseThrow().status()).isEqualTo(SwapStatus.PENDING_APPROVAL);
    }

    /** 모임장을 넘긴다 — 멤버는 그대로. */
    private void handOver(UUID newOwner) {
        Set<UUID> everyone = new java.util.HashSet<>(world.people);
        everyone.add(world.owner);
        world.teams.team(world.teamId, newOwner, everyone);
    }

    private static void assertEnded(ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOf(FixedRosterTeams.Ended.class);
    }

    // ---- STALE ----

    @Test
    void aChangedCellClosesTheRequestAsStaleOnAccept() {
        Roster roster = published(SwapRules.DEFAULT);
        RosterSwap swap = swap(roster, minji, DEC_12, OPEN, seoyeon, DEC_12, CLOSE);
        paintAndPublish(roster, seoyeon, DEC_12, CLOSE, CASHIER);

        assertState(() -> world.answerSwap.accept(seoyeon, swap.id()), RosterSwapStateException.Reason.STALE);

        RosterSwap stale = world.swaps.find(swap.id()).orElseThrow();
        assertThat(stale.status()).isEqualTo(SwapStatus.STALE);
        assertThat(stale.closedReason()).isEqualTo(RosterSwap.ClosedReason.CELLS_CHANGED);
        assertThat(world.swapNotices).last().isEqualTo("closed:STALE");
    }

    @Test
    void aChangedCellClosesAnAcceptedRequestAsStaleOnApproval() {
        Roster roster = published(SwapRules.DEFAULT);
        RosterSwap give = give(roster, minji, DEC_12, OPEN, junho);
        world.answerSwap.accept(junho, give.id());
        paintAndPublish(roster, junho, DEC_12, CLOSE, BARISTA);

        assertState(
                () -> world.answerSwap.approve(world.owner, give.id(), true), RosterSwapStateException.Reason.STALE);
        assertThat(world.swaps.find(give.id()).orElseThrow().status()).isEqualTo(SwapStatus.STALE);
    }

    @Test
    void leavingTheRosterOrTheTeamOrDeletingTheRosterClosesOpenRequests() {
        Roster roster = published(SwapRules.DEFAULT);
        RosterSwap removed = give(roster, minji, DEC_12, OPEN, junho);
        RosterSwap departed = swap(roster, haeun, DEC_9, OPEN, seoyeon, DEC_14, OPEN);
        RosterSwap deleted = swap(roster, doyun, DEC_13, OPEN, world.owner, DEC_14, CLOSE);

        world.members.remove(world.owner, roster.id(), junho);
        world.teams.leave(world.teamId, seoyeon);
        world.members.departTeam(world.teamId, seoyeon);

        assertThat(world.swaps.find(removed.id()).orElseThrow().status()).isEqualTo(SwapStatus.STALE);
        assertThat(world.swaps.find(removed.id()).orElseThrow().closedReason())
                .isEqualTo(RosterSwap.ClosedReason.MEMBER_LEFT);
        assertThat(world.swaps.find(departed.id()).orElseThrow().status()).isEqualTo(SwapStatus.STALE);
        assertThat(world.swaps.find(deleted.id()).orElseThrow().status()).isEqualTo(SwapStatus.PENDING_ACCEPT);

        world.delete.delete(world.owner, roster.id());

        RosterSwap gone = world.swaps.find(deleted.id()).orElseThrow();
        assertThat(gone.status()).isEqualTo(SwapStatus.STALE);
        assertThat(gone.closedReason()).isEqualTo(RosterSwap.ClosedReason.ROSTER_DELETED);
        assertNotFound(() -> world.viewSwaps.get(doyun, deleted.id()));
    }

    @Test
    void aBlockBetweenThePairClosesTheRequestOnAcceptWithoutSayingWhy() {
        Roster roster = published(SwapRules.DEFAULT);
        RosterSwap give = give(roster, minji, DEC_12, OPEN, junho);
        world.block(junho, minji);

        assertState(() -> world.answerSwap.accept(junho, give.id()), RosterSwapStateException.Reason.STALE);
        assertThat(world.swaps.find(give.id()).orElseThrow().closedReason())
                .isEqualTo(RosterSwap.ClosedReason.PAIR_BLOCKED);
    }

    // ---- 초안(W1)·지난날 ----

    @Test
    void anOwnerDraftThatAlreadyChangedTheCellIsKept() {
        Roster roster = published(SwapRules.DEFAULT);
        world.assign.replaceDays(world.owner, roster.id(), List.of(paint(junho, DEC_12, CLOSE, BARISTA)));
        RosterSwap give = give(roster, minji, DEC_12, OPEN, junho);
        world.answerSwap.accept(junho, give.id());

        RosterSwap applied = world.answerSwap.approve(world.owner, give.id(), false);

        assertThat(applied.draftKept()).isTrue();
        assertThat(world.viewSwaps.get(world.owner, give.id()).swap().draftKept())
                .isTrue();
        assertThat(world.view.get(world.owner, roster.id()).assignments())
                .as("초안이 이긴다 — 민지의 오픈도 준호의 마감도 그대로")
                .contains(RosterAssignment.manual(world.member(roster.id(), junho), DEC_12, CLOSE, BARISTA))
                .anyMatch(cell -> cell.memberId().equals(world.member(roster.id(), minji))
                        && cell.date().equals(DEC_12));
        assertThat(published(roster, junho, DEC_12))
                .map(RosterAssignment::shiftId)
                .contains(OPEN);
    }

    @Test
    void applyingNeverTouchesPastDays() {
        Roster roster = published(SwapRules.DEFAULT);
        world.clock.set(Instant.parse("2026-12-10T03:00:00Z"));

        assertThatThrownBy(() -> world.rosters.locked(
                        roster.id(),
                        locked -> world.publish.applyChange(
                                locked,
                                new CellChange(
                                        List.of(RosterAssignment.manual(haeun, DEC_9, OPEN, BARISTA)),
                                        List.of(RosterAssignment.manual(junho, DEC_9, OPEN, BARISTA))),
                                UUID.randomUUID(),
                                world.owner,
                                world.clock.instant())))
                .isInstanceOfSatisfying(RosterStateException.class, state -> assertThat(state.reason())
                        .isEqualTo(RosterStateException.Reason.DAY_PASSED));
    }

    // ---- 보기 ----

    @Test
    void theTargetSeesTheNumbersAfterTheChangeAndThePublishedTableMarksTheCells() {
        Roster roster = published(SwapRules.DEFAULT);
        RosterSwap give = give(roster, minji, DEC_12, OPEN, junho);

        SwapView seen = world.viewSwaps.get(junho, give.id());

        assertThat(seen.viewerIsOwner()).isFalse();
        assertThat(seen.check().violations()).isEmpty();
        assertThat(seen.check().target().workDays()).isEqualTo(1);
        assertThat(seen.check().requester().workDays()).isZero();
        assertThat(seen.check().requester().consecutiveDays()).as("민지는 그날 쉰다").isZero();

        PublishedSwaps mine = world.viewSwaps.onPublished(minji, world.published.table(minji, roster.id()));
        PublishedSwaps others = world.viewSwaps.onPublished(haeun, world.published.table(haeun, roster.id()));
        PublishedSwaps owners =
                world.viewSwaps.onPublished(world.owner, world.published.table(world.owner, roster.id()));

        assertThat(mine.open()).containsOnlyKeys(new CellKey(world.member(roster.id(), minji), DEC_12, OPEN));
        assertThat(others.open()).as("진행 중인 바꾸기는 두 사람과 모임장만").isEmpty();
        assertThat(owners.open()).containsOnlyKeys(new CellKey(world.member(roster.id(), minji), DEC_12, OPEN));

        world.answerSwap.accept(junho, give.id());
        world.answerSwap.approve(world.owner, give.id(), false);

        PublishedSwaps after = world.viewSwaps.onPublished(haeun, world.published.table(haeun, roster.id()));
        assertThat(after.open()).isEmpty();
        assertThat(after.applied()).containsOnlyKeys(new CellKey(world.member(roster.id(), junho), DEC_12, OPEN));
        assertThat(after.applied()
                        .get(new CellKey(world.member(roster.id(), junho), DEC_12, OPEN))
                        .requesterId())
                .isEqualTo(minji);
        assertThat(world.viewSwaps.get(minji, give.id()).check())
                .as("닫힌 요청은 다시 세지 않는다")
                .isNull();
    }

    // ---- 대신할 사람 찾기 ----

    @Test
    void anOpenCallAsksEverySelectableCandidateAsTheyAreNow() {
        Roster roster = published(SwapRules.DEFAULT);

        RosterSwap call = openCall(roster, minji, DEC_12, OPEN);

        assertThat(call.kind()).isEqualTo(SwapKind.OPEN_CALL);
        assertThat(call.status()).isEqualTo(SwapStatus.PENDING_ACCEPT);
        assertThat(call.targetId()).isNull();
        assertThat(call.deadline()).isEqualTo(DEC_12_DEADLINE);
        assertThat(world.swaps.invitees(call.id()))
                .as("고를 수 있는 넘기기 후보 모두 — 조건 어김·바리스타 아님·안 돼요·그날 근무·차단 관계는 묻지 않는다")
                .extracting(SwapInvitee::userId)
                .containsExactlyInAnyOrder(junho, world.owner);
        assertThat(world.swaps.invitees(call.id())).allMatch(invitee -> invitee.answer() == SwapInvitee.Answer.NONE);
        assertThat(world.swapNotices).containsExactly("invited:2");
        assertState(() -> give(roster, minji, DEC_12, OPEN, junho), RosterSwapStateException.Reason.SHIFT_BUSY);
        assertInvalid(
                () -> world.requestSwap.request(
                        haeun, roster.id(), new NewSwap(SwapKind.OPEN_CALL, DEC_9, OPEN, junho, null, null, null)),
                InvalidRosterSwapException.Reason.INVALID_TARGET);
    }

    @Test
    void anOpenCallWithNobodyToAskIsNotCreated() {
        Roster roster = published(SwapRules.DEFAULT);
        // 준호는 그날 근무가 생기고, 모임장은 11일 마감 뒤 12일 오픈이면 휴식 8시간이다.
        paintAndPublish(roster, junho, DEC_12, CLOSE, BARISTA);
        paintAndPublish(roster, world.owner, DEC_11, CLOSE, BARISTA);

        assertState(() -> openCall(roster, minji, DEC_12, OPEN), RosterSwapStateException.Reason.NO_CANDIDATES);
        assertThat(world.swaps.listByRoster(roster.id(), Set.of())).isEmpty();
    }

    @Test
    void theFirstInviteeToTakeItWinsAndTheOthersAreToldItIsTaken() {
        Roster roster = published(SwapRules.DEFAULT);
        RosterSwap call = openCall(roster, haeun, DEC_9, OPEN);
        assertThat(world.swaps.invitees(call.id()))
                .extracting(SwapInvitee::userId)
                .contains(junho, seoyeon, doyun, minji);

        RosterSwap taken = world.answerSwap.accept(junho, call.id());

        assertThat(taken.status()).isEqualTo(SwapStatus.PENDING_APPROVAL);
        assertThat(taken.targetId()).isEqualTo(junho);
        assertThat(world.swapNotices).containsExactly("invited:7", "taken:PENDING_ACCEPT", "approval:PENDING_APPROVAL");
        assertState(() -> world.viewSwaps.get(seoyeon, call.id()), RosterSwapStateException.Reason.TAKEN);
        assertState(() -> world.answerSwap.accept(seoyeon, call.id()), RosterSwapStateException.Reason.TAKEN);
        assertState(() -> world.answerSwap.decline(doyun, call.id()), RosterSwapStateException.Reason.TAKEN);
        assertThatThrownBy(() -> world.viewSwaps.get(seoyeon, call.id()))
                .isInstanceOfSatisfying(RosterSwapStateException.class, refused -> assertThat(refused.status())
                        .as("다른 사람이 맡은 뒤의 상태는 말하지 않는다")
                        .isNull());
        assertNotAllowed(() -> world.answerSwap.accept(junho, call.id()), SwapStatus.PENDING_APPROVAL);
        assertState(() -> world.answerSwap.accept(world.owner, call.id()), RosterSwapStateException.Reason.TAKEN);
        assertThat(world.viewSwaps.get(world.owner, call.id()).swap().targetId())
                .as("모임장은 물은 사람이었어도 승인할 요청을 본다")
                .isEqualTo(junho);
        assertThat(world.viewSwaps.get(junho, call.id()).invitees())
                .as("맡은 사람도 자기 줄만")
                .extracting(SwapInvitee::userId)
                .containsExactly(junho);
        assertThat(world.viewSwaps.get(haeun, call.id()).invitees()).hasSize(7);
        assertThat(world.viewSwaps.get(junho, call.id()).check().target().workDays())
                .isEqualTo(1);

        RosterSwap applied = world.answerSwap.approve(world.owner, call.id(), false);

        assertThat(applied.status()).isEqualTo(SwapStatus.APPLIED);
        assertThat(published(roster, junho, DEC_9))
                .map(RosterAssignment::shiftId)
                .contains(OPEN);
        assertThat(published(roster, haeun, DEC_9)).isEmpty();
        assertThat(world.calendar.of(junho)).hasSize(1);
    }

    @Test
    void inviteesSeeOnlyTheirOwnInviteBeforeAnyoneTakesIt() {
        Roster roster = published(SwapRules.DEFAULT);
        RosterSwap call = openCall(roster, minji, DEC_12, OPEN);

        SwapView asked = world.viewSwaps.get(junho, call.id());
        SwapView mine = world.viewSwaps.get(minji, call.id());

        assertThat(asked.invitees()).extracting(SwapInvitee::userId).containsExactly(junho);
        assertThat(asked.check().violations()).isEmpty();
        assertThat(asked.check().target().workDays()).as("맡으면 근무 1일").isEqualTo(1);
        assertThat(mine.invitees()).extracting(SwapInvitee::userId).containsExactlyInAnyOrder(junho, world.owner);
        assertThat(mine.check()).as("아직 맡은 사람이 없다").isNull();
        assertThat(world.viewSwaps
                        .list(world.owner, roster.id(), Set.of())
                        .getFirst()
                        .invitees())
                .hasSize(2);
        assertNotFound(() -> world.viewSwaps.get(haeun, call.id()));
        assertNotFound(() -> world.viewSwaps.get(doyun, call.id()));
        assertNotFound(() -> world.answerSwap.accept(haeun, call.id()));
        assertNotAllowed(() -> world.answerSwap.cancel(junho, call.id()), SwapStatus.PENDING_ACCEPT);
        assertNotAllowed(() -> world.answerSwap.decline(minji, call.id()), SwapStatus.PENDING_ACCEPT);
        assertNotAllowed(() -> world.answerSwap.accept(minji, call.id()), SwapStatus.PENDING_ACCEPT);
        assertThat(world.viewSwaps
                        .onPublished(junho, world.published.table(junho, roster.id()))
                        .open())
                .as("게시된 표의 진행 중 표시는 두 사람과 모임장만")
                .isEmpty();
    }

    @Test
    void whenEveryoneDeclinesItClosesAndTheRequesterAlertsTheOwnerOnce() {
        Roster roster = published(SwapRules.DEFAULT);
        RosterSwap call = openCall(roster, minji, DEC_12, OPEN);
        assertNotAllowed(() -> world.answerSwap.alertOwner(minji, call.id()), SwapStatus.PENDING_ACCEPT);

        RosterSwap stillOpen = world.answerSwap.decline(junho, call.id());

        assertThat(stillOpen.status()).isEqualTo(SwapStatus.PENDING_ACCEPT);
        assertThat(world.swaps.invitees(call.id()))
                .filteredOn(invitee -> invitee.userId().equals(junho))
                .singleElement()
                .satisfies(invitee -> {
                    assertThat(invitee.answer()).isEqualTo(SwapInvitee.Answer.DECLINED);
                    assertThat(invitee.answeredAt()).isEqualTo(RosterWorld.NOW);
                });
        assertNotAllowed(() -> world.answerSwap.decline(junho, call.id()), SwapStatus.PENDING_ACCEPT);
        assertNotAllowed(() -> world.answerSwap.accept(junho, call.id()), SwapStatus.PENDING_ACCEPT);

        RosterSwap declined = world.answerSwap.decline(world.owner, call.id());

        assertThat(declined.status()).isEqualTo(SwapStatus.DECLINED);
        assertThat(world.swapNotices).containsExactly("invited:2", "allDeclined:DECLINED");
        assertNotAllowed(() -> world.answerSwap.alertOwner(junho, call.id()), SwapStatus.DECLINED);
        assertNotAllowed(() -> world.answerSwap.alertOwner(world.owner, call.id()), SwapStatus.DECLINED);

        RosterSwap alerted = world.answerSwap.alertOwner(minji, call.id());

        assertThat(alerted.ownerAlertedAt()).isEqualTo(RosterWorld.NOW);
        assertThat(world.swaps.find(call.id()).orElseThrow().ownerAlertedAt()).isEqualTo(RosterWorld.NOW);
        assertThat(world.swapNotices).last().isEqualTo("ownerAlerted:DECLINED");
        assertNotAllowed(() -> world.answerSwap.alertOwner(minji, call.id()), SwapStatus.DECLINED);
        assertThat(world.swapNotices)
                .filteredOn(notice -> notice.startsWith("ownerAlerted"))
                .hasSize(1);
        assertThat(openCall(roster, minji, DEC_12, OPEN).status())
                .as("닫히면 같은 근무로 다시 물을 수 있다")
                .isEqualTo(SwapStatus.PENDING_ACCEPT);
    }

    @Test
    void theOwnerCanBeAlertedOnlyWhenNobodyTookIt() {
        Roster roster = published(SwapRules.DEFAULT);
        RosterSwap expiring = openCall(roster, minji, DEC_12, OPEN);
        RosterSwap rejected = openCall(roster, haeun, DEC_9, OPEN);
        world.answerSwap.accept(junho, rejected.id());
        world.answerSwap.reject(world.owner, rejected.id());
        RosterSwap give = give(roster, doyun, DEC_13, OPEN, junho);
        world.answerSwap.decline(junho, give.id());

        assertNotAllowed(() -> world.answerSwap.alertOwner(haeun, rejected.id()), SwapStatus.REJECTED);
        assertNotAllowed(() -> world.answerSwap.alertOwner(doyun, give.id()), SwapStatus.DECLINED);

        world.clock.set(DEC_12_DEADLINE);
        assertState(() -> world.answerSwap.accept(junho, expiring.id()), RosterSwapStateException.Reason.EXPIRED);

        assertThat(world.answerSwap.alertOwner(minji, expiring.id()).ownerAlertedAt())
                .isEqualTo(DEC_12_DEADLINE);
    }

    // ---- 마감 정기 작업 ----

    /**
     * 마감이 지난 열린 요청(수락 기다림·승인 기다림·아무도 맡지 않은 대신할 사람 찾기)은 정기 작업이 EXPIRED로 닫는다 — 닫힘 알림은 요청마다 한 번이고
     * 다시 돌려도 다시 닫지 않는다. 마감 전인 것은 그대로다. 닫힌 대신할 사람 찾기는 맡을 수 없고, 요청한 사람은 모임장에게 알릴 수 있다.
     */
    @Test
    void theDeadlineJobExpiresOpenRequestsOnceAndClosesOpenCallInvites() {
        Roster roster = published(SwapRules.DEFAULT);
        RosterSwap pendingAccept = give(roster, minji, DEC_12, OPEN, junho);
        RosterSwap call = openCall(roster, haeun, DEC_9, OPEN);
        RosterSwap pendingApproval = give(roster, doyun, DEC_13, OPEN, junho);
        world.answerSwap.accept(junho, pendingApproval.id());
        RosterSwap approvalBeforeTheDeadline =
                world.swaps.find(pendingApproval.id()).orElseThrow();
        assertThat(approvalBeforeTheDeadline.status()).isEqualTo(SwapStatus.PENDING_APPROVAL);
        world.swapNotices.clear();

        world.clock.set(DEC_12_DEADLINE);
        int first = world.expireSwaps.expireDue(1);
        int second = world.expireSwaps.expireDue(1);

        assertThat(first).isEqualTo(2);
        assertThat(second).as("두 번 돌아도 다시 닫지 않는다").isZero();
        assertThat(world.swaps.find(pendingAccept.id()).orElseThrow().status()).isEqualTo(SwapStatus.EXPIRED);
        assertThat(world.swaps.find(call.id()).orElseThrow().status()).isEqualTo(SwapStatus.EXPIRED);
        assertThat(world.swaps.find(pendingApproval.id()).orElseThrow().status())
                .as("13일 오픈의 마감(12월 11일 22:00 UTC)은 아직이다")
                .isEqualTo(SwapStatus.PENDING_APPROVAL);
        assertThat(world.swapNotices).containsExactly("closed:EXPIRED", "closed:EXPIRED");
        assertNotAllowed(() -> world.answerSwap.accept(junho, call.id()), SwapStatus.EXPIRED);
        assertNotAllowed(() -> world.answerSwap.decline(junho, call.id()), SwapStatus.EXPIRED);
        assertThat(world.answerSwap.alertOwner(haeun, call.id()).ownerAlertedAt())
                .isEqualTo(DEC_12_DEADLINE);

        world.clock.set(Instant.parse("2026-12-11T22:00:00Z"));
        assertThat(world.expireSwaps.expireDue(10)).isEqualTo(1);
        assertThat(world.swaps.find(pendingApproval.id()).orElseThrow().status())
                .isEqualTo(SwapStatus.EXPIRED);
        assertThat(world.swaps.open(roster.id())).isEmpty();
    }

    @Test
    void theDeadlineJobSkipsDeletedRosters() {
        Roster roster = published(SwapRules.DEFAULT);
        give(roster, minji, DEC_12, OPEN, junho);
        world.delete.delete(world.owner, roster.id());
        world.swapNotices.clear();

        world.clock.set(DEC_12_DEADLINE);

        assertThat(world.expireSwaps.expireDue(5)).isZero();
        assertThat(world.swapNotices).isEmpty();
    }

    // ---- 물을 사람이 없을 때 모임장에게 알리기 ----

    /**
     * 대신할 사람 찾기에 물을 사람이 0명이면 요청 없이 모임장에게 한 번 알린다 — 서버가 다시 센다. 두 번째는 처음 알린 때를 돌려주고 다시 보내지 않는다.
     * 후보 보기에 "알렸어요"가 남는다.
     */
    @Test
    void withNobodyToAskTheRequesterAlertsTheOwnerOncePerShift() {
        Roster roster = published(SwapRules.DEFAULT);
        assertState(
                () -> world.requestSwap.alertOwner(minji, roster.id(), DEC_12, OPEN),
                RosterSwapStateException.Reason.HAS_CANDIDATES);
        paintAndPublish(roster, junho, DEC_12, CLOSE, BARISTA);
        paintAndPublish(roster, world.owner, DEC_11, CLOSE, BARISTA);
        world.swapNotices.clear();

        var first = world.requestSwap.alertOwner(minji, roster.id(), DEC_12, OPEN);
        world.clock.set(RosterWorld.NOW.plusSeconds(3600));
        var second = world.requestSwap.alertOwner(minji, roster.id(), DEC_12, OPEN);

        assertThat(first.alreadyAlerted()).isFalse();
        assertThat(first.alertedAt()).isEqualTo(RosterWorld.NOW);
        assertThat(second.alreadyAlerted()).isTrue();
        assertThat(second.alertedAt()).as("처음 알린 때").isEqualTo(RosterWorld.NOW);
        assertThat(world.swapNotices).containsExactly("shiftOwnerAlerted:" + DEC_12 + ":" + OPEN);
        assertThat(world.requestSwap
                        .candidates(minji, roster.id(), DEC_12, OPEN, SwapKind.OPEN_CALL)
                        .ownerAlertedAt())
                .isEqualTo(RosterWorld.NOW);
        assertThat(world.requestSwap
                        .candidates(minji, roster.id(), DEC_12, OPEN, SwapKind.GIVE)
                        .ownerAlertedAt())
                .as("대신할 사람 찾기에만 싣는다")
                .isNull();
        assertThat(world.swaps.listByRoster(roster.id(), Set.of()))
                .as("요청은 생기지 않는다")
                .isEmpty();
    }

    @Test
    void theServerRechecksTheOwnerAlertWithoutARequest() {
        Roster roster = published(SwapRules.DEFAULT);
        Roster off = published(new SwapRules(false, true, 24));

        assertInvalid(
                () -> world.requestSwap.alertOwner(minji, roster.id(), DEC_12, CLOSE),
                InvalidRosterSwapException.Reason.CELL_NOT_FOUND);
        assertInvalid(
                () -> world.requestSwap.alertOwner(doyun, roster.id(), DEC_12, OPEN),
                InvalidRosterSwapException.Reason.CELL_NOT_FOUND);
        assertThatThrownBy(() -> world.requestSwap.alertOwner(outsider, roster.id(), DEC_12, OPEN))
                .isInstanceOf(RosterNotFoundException.class);
        assertState(
                () -> world.requestSwap.alertOwner(minji, off.id(), DEC_12, OPEN),
                RosterSwapStateException.Reason.DISABLED);
        assertState(
                () -> world.requestSwap.alertOwner(world.owner, roster.id(), DEC_14, CLOSE),
                RosterSwapStateException.Reason.OWNER_EDITS);
        give(roster, minji, DEC_12, OPEN, junho);
        assertState(
                () -> world.requestSwap.alertOwner(minji, roster.id(), DEC_12, OPEN),
                RosterSwapStateException.Reason.SHIFT_BUSY);
        world.clock.set(DEC_12_DEADLINE);
        assertState(
                () -> world.requestSwap.alertOwner(minji, roster.id(), DEC_12, OPEN),
                RosterSwapStateException.Reason.EXPIRED);
        assertThat(world.swapNotices).noneMatch(notice -> notice.startsWith("shiftOwnerAlerted"));
    }

    @Test
    void aTakerIsRecheckedAtTheMomentTheyTakeAndTheRequestStaysOpen() {
        Roster roster = published(SwapRules.DEFAULT);
        RosterSwap call = openCall(roster, haeun, DEC_9, OPEN);
        // 그사이 모임장이 준호에게 8일 마감을, 서연에게 9일 마감을 넣어 게시했다.
        paintAndPublish(roster, junho, RosterWorld.DEC_1.plusDays(7), CLOSE, BARISTA);
        paintAndPublish(roster, seoyeon, DEC_9, CLOSE, BARISTA);
        world.block(haeun, doyun);

        assertThatThrownBy(() -> world.answerSwap.accept(junho, call.id()))
                .isInstanceOfSatisfying(
                        RosterSwapBreaksConditionsException.class, breaks -> assertThat(breaks.violations())
                                .extracting(violation -> violation.kind())
                                .containsExactly(ViolationKind.MIN_REST_HOURS));
        assertState(() -> world.answerSwap.accept(seoyeon, call.id()), RosterSwapStateException.Reason.CANNOT_TAKE);
        assertNotFound(() -> world.answerSwap.accept(doyun, call.id()));
        assertNotFound(() -> world.viewSwaps.get(doyun, call.id()));
        RosterSwap current = world.swaps.find(call.id()).orElseThrow();
        assertThat(current.status()).isEqualTo(SwapStatus.PENDING_ACCEPT);
        assertThat(current.targetId()).isNull();

        assertThat(world.answerSwap.accept(minji, call.id()).targetId()).isEqualTo(minji);
    }

    @Test
    void everyoneDeclinedCountsOnlyInviteesWhoCanStillTakeIt() {
        Roster roster = published(SwapRules.DEFAULT);
        RosterSwap call = openCall(roster, minji, DEC_12, OPEN);
        world.block(minji, world.owner);

        assertThat(world.answerSwap.decline(junho, call.id()).status())
                .as("모임장은 요청한 사람과 차단 관계가 돼 기다리지 않는다")
                .isEqualTo(SwapStatus.DECLINED);
    }

    @Test
    void theOwnerTakingItSkipsApprovalAndTheRequesterCanCancelBeforeAnyoneTakesIt() {
        Roster roster = published(SwapRules.DEFAULT);
        RosterSwap call = openCall(roster, minji, DEC_12, OPEN);

        assertThat(world.answerSwap.accept(world.owner, call.id()).status()).isEqualTo(SwapStatus.APPLIED);
        assertThat(published(roster, world.owner, DEC_12)).isPresent();

        RosterSwap cancelled = openCall(roster, haeun, DEC_9, OPEN);
        assertThat(world.answerSwap.cancel(haeun, cancelled.id()).status()).isEqualTo(SwapStatus.CANCELLED);
        assertNotAllowed(() -> world.answerSwap.accept(junho, cancelled.id()), SwapStatus.CANCELLED);
        assertNotAllowed(() -> world.answerSwap.decline(junho, cancelled.id()), SwapStatus.CANCELLED);
        assertThat(world.viewSwaps.get(junho, cancelled.id()).swap().status())
                .as("물은 사람은 닫힌 초대를 볼 수 있다")
                .isEqualTo(SwapStatus.CANCELLED);

        RosterSwap again = openCall(roster, haeun, DEC_9, OPEN);
        world.answerSwap.accept(junho, again.id());
        assertThat(world.answerSwap.cancel(junho, again.id()).status())
                .as("맡은 사람도 승인 전에는 취소할 수 있다")
                .isEqualTo(SwapStatus.CANCELLED);
    }

    @Test
    void anOpenCallClosesAsStaleWhenTheRequestersShiftChangesOrTheyLeave() {
        Roster roster = published(SwapRules.DEFAULT);
        RosterSwap changed = openCall(roster, minji, DEC_12, OPEN);
        RosterSwap left = openCall(roster, haeun, DEC_9, OPEN);
        paintAndPublish(roster, minji, DEC_12, CLOSE, BARISTA);

        assertState(() -> world.answerSwap.accept(junho, changed.id()), RosterSwapStateException.Reason.STALE);
        assertThat(world.swaps.find(changed.id()).orElseThrow().closedReason())
                .isEqualTo(RosterSwap.ClosedReason.CELLS_CHANGED);

        world.members.remove(world.owner, roster.id(), haeun);

        assertThat(world.swaps.find(left.id()).orElseThrow().status()).isEqualTo(SwapStatus.STALE);
    }

    // ---- 도움 ----

    private RosterSwap openCall(Roster roster, UUID from, LocalDate date, String shiftId) {
        return world.requestSwap.request(
                from, roster.id(), new NewSwap(SwapKind.OPEN_CALL, date, shiftId, null, null, null, "몸이 안 좋아요"));
    }

    /** 근무 바꾸기 묶음만 다른 근무 규칙으로 표를 심고 서울 시간대로 게시한다. */
    private Roster published(SwapRules swap) {
        RuleBook rules = RuleBook.of(
                List.of(new Position(BARISTA, "바리스타", "바"), new Position(CASHIER, "캐셔", "캐")),
                List.of(
                        ShiftType.of(OPEN, "오픈", "D", LocalTime.of(7, 0), LocalTime.of(15, 0), 60, null, "blue"),
                        ShiftType.of(CLOSE, "마감", "E", LocalTime.of(15, 0), LocalTime.of(23, 0), 60, null, "orange")),
                List.of(new Demand(OPEN, BARISTA, 0, 0), new Demand(CLOSE, BARISTA, 0, 0)),
                HolidayMode.WEEKEND,
                List.of(
                        new Condition(ConditionType.MAX_CONSECUTIVE_DAYS, 3, true),
                        new Condition(ConditionType.MIN_REST_HOURS, 11, true),
                        new Condition(ConditionType.ONE_SHIFT_PER_DAY, null, true)),
                List.of(),
                swap);
        RosterTemplate template = RosterTemplate.create(world.teamId, world.owner, "바꾸기", rules, RosterWorld.NOW);
        world.templates.insert(template);
        List<MemberInput> members = new java.util.ArrayList<>(List.of(
                both(minji, BARISTA),
                both(seoyeon, BARISTA, CASHIER),
                both(doyun, BARISTA),
                both(jihoon, CASHIER),
                both(haeun, BARISTA),
                both(junho, BARISTA),
                both(yuna, CASHIER),
                both(sora, BARISTA),
                both(blockedOne, BARISTA),
                both(world.owner, BARISTA)));
        Roster created = world.create.create(
                world.owner,
                world.teamId,
                new NewRoster(
                        "12월 앞 근무표",
                        RosterWorld.DEC_1,
                        DEC_14,
                        RosterMode.DIRECT,
                        template.id(),
                        null,
                        members,
                        List.of()));
        Roster roster = world.seedEditing(created);
        world.assign.replaceDays(
                world.owner,
                roster.id(),
                List.of(
                        paint(minji, DEC_12, OPEN, BARISTA),
                        paint(seoyeon, DEC_12, CLOSE, BARISTA),
                        paint(seoyeon, DEC_14, OPEN, BARISTA),
                        paint(doyun, DEC_11, CLOSE, BARISTA),
                        paint(doyun, DEC_13, OPEN, BARISTA),
                        paint(jihoon, DEC_12, CLOSE, CASHIER),
                        paint(haeun, DEC_9, OPEN, BARISTA),
                        paint(haeun, DEC_10, OPEN, BARISTA),
                        paint(haeun, DEC_11, OPEN, BARISTA),
                        paint(world.owner, DEC_14, CLOSE, BARISTA)));
        world.requests.replace(
                roster.id(),
                new MemberRequest(
                        world.member(roster.id(), sora),
                        List.of(new RequestDay(DEC_12, RequestKind.UNAVAILABLE, null)),
                        null,
                        null,
                        RosterWorld.NOW),
                RosterWorld.NOW);
        world.block(minji, blockedOne);
        world.publish.publish(world.owner, roster.id(), SEOUL, openWarnings(roster));
        return world.rosters.find(roster.id()).orElseThrow();
    }

    private int openWarnings(Roster roster) {
        return world.check.warnings(world.owner, roster.id()).openWarnings();
    }

    /** 모임장이 그 사람의 그날을 한 칸으로 칠하고 다시 게시한다. */
    private void paintAndPublish(Roster roster, UUID userId, LocalDate date, String shiftId, String positionId) {
        world.assign.replaceDays(world.owner, roster.id(), List.of(paint(userId, date, shiftId, positionId)));
        world.publish.publish(world.owner, roster.id(), SEOUL, openWarnings(roster));
    }

    private RosterSwap give(Roster roster, UUID from, LocalDate date, String shiftId, UUID to) {
        return world.requestSwap.request(
                from, roster.id(), new NewSwap(SwapKind.GIVE, date, shiftId, to, null, null, "병원 예약이 있어요"));
    }

    private RosterSwap swap(
            Roster roster, UUID from, LocalDate date, String shiftId, UUID to, LocalDate toDate, String toShiftId) {
        return world.requestSwap.request(
                from, roster.id(), new NewSwap(SwapKind.SWAP, date, shiftId, to, toDate, toShiftId, null));
    }

    private java.util.Optional<RosterAssignment> published(Roster roster, UUID userId, LocalDate date) {
        return world.rosters.publishedSnapshot(roster.id()).orElseThrow().assignments().stream()
                .filter(cell -> cell.memberId().equals(world.member(roster.id(), userId))
                        && cell.date().equals(date))
                .findFirst();
    }

    private UUID scheduleOf(Roster roster, UUID userId, LocalDate date, String shiftId) {
        int revision = world.rosters.find(roster.id()).orElseThrow().publishedRevision();
        return world.rosters
                .locked(roster.id(), locked -> locked.linkedCells(revision).stream()
                        .filter(linked -> linked.cell()
                                .key()
                                .equals(new CellKey(world.member(roster.id(), userId), date, shiftId)))
                        .map(LinkedCell::scheduleId)
                        .findFirst()
                        .orElseThrow())
                .orElseThrow();
    }

    private RosterCard ownerCard(Roster roster) {
        return world.cards.of(world.owner, world.teamId).cards().stream()
                .filter(card -> card.roster().id().equals(roster.id()))
                .findFirst()
                .orElseThrow();
    }

    private static SwapCandidate candidate(SwapCandidates found, UUID userId) {
        return found.candidates().stream()
                .filter(candidate -> candidate.userId().equals(userId))
                .findFirst()
                .orElseThrow();
    }

    private static SwapCandidate to(SwapCandidates found, UUID userId, LocalDate date, String shiftId) {
        return found.candidates().stream()
                .filter(candidate -> candidate.userId().equals(userId)
                        && candidate.to().date().equals(date)
                        && candidate.to().shiftId().equals(shiftId))
                .findFirst()
                .orElseThrow();
    }

    private static MemberInput both(UUID userId, String... positions) {
        return new MemberInput(userId, List.of(positions), null);
    }

    private static DayChange paint(UUID userId, LocalDate date, String shiftId, String positionId) {
        return new DayChange(userId, date, List.of(new DayChange.ShiftChoice(shiftId, positionId, false)));
    }

    private static void assertInvalid(ThrowingCallable call, InvalidRosterSwapException.Reason reason) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(InvalidRosterSwapException.class, invalid -> assertThat(invalid.reason())
                        .isEqualTo(reason));
    }

    private static void assertState(ThrowingCallable call, RosterSwapStateException.Reason reason) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(RosterSwapStateException.class, state -> assertThat(state.reason())
                        .isEqualTo(reason));
    }

    private static void assertNotAllowed(ThrowingCallable call, SwapStatus status) {
        assertThatThrownBy(call).isInstanceOfSatisfying(RosterSwapStateException.class, state -> {
            assertThat(state.reason()).isEqualTo(RosterSwapStateException.Reason.NOT_ALLOWED);
            assertThat(state.status()).isEqualTo(status);
        });
    }

    private static void assertNotFound(ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOf(RosterSwapNotFoundException.class);
    }
}
