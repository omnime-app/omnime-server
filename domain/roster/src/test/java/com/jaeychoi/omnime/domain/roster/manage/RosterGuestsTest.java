package com.jaeychoi.omnime.domain.roster.manage;

import static com.jaeychoi.omnime.domain.roster.RosterFixtures.BARISTA;
import static com.jaeychoi.omnime.domain.roster.RosterFixtures.OPEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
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
import com.jaeychoi.omnime.domain.roster.ask.AskRosterMember.NewAsk;
import com.jaeychoi.omnime.domain.roster.check.Candidate;
import com.jaeychoi.omnime.domain.roster.check.CandidateKind;
import com.jaeychoi.omnime.domain.roster.publish.RosterNotice;
import com.jaeychoi.omnime.domain.roster.request.RequestDay;
import com.jaeychoi.omnime.domain.roster.request.RequestInput;
import com.jaeychoi.omnime.domain.roster.request.RequestKind;
import com.jaeychoi.omnime.domain.roster.request.RequestStatus;
import com.jaeychoi.omnime.domain.roster.rules.InvalidRuleBookException;
import com.jaeychoi.omnime.domain.roster.rules.Pair;
import com.jaeychoi.omnime.domain.roster.rules.PairKind;
import com.jaeychoi.omnime.domain.roster.swap.InvalidRosterSwapException;
import com.jaeychoi.omnime.domain.roster.swap.RequestRosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.SwapCandidate;
import com.jaeychoi.omnime.domain.roster.swap.SwapKind;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplate;

/**
 * 임시 멤버(임시 멤버 서버 2) — 가입하지 않은 사람을 근무표에만 이름으로 넣는다. 계산·칸·짝·신청(모임장이 대신 입력)은 회원 멤버와 같고, 회원을
 * 향하는 일(캘린더 일정·알림·다시 알리기·물어보기·근무 바꾸기)에는 들지 않는다 — 서버가 막는다.
 */
class RosterGuestsTest {

    private static final String SEOUL = "Asia/Seoul";
    private static final Instant DEADLINE = RosterWorld.NOW.plus(Duration.ofDays(3));
    private static final LocalDate DEC_3 = RosterWorld.DEC_1.plusDays(2);
    private static final LocalDate DEC_12 = RosterWorld.DEC_1.plusDays(11);

    private final RosterWorld world = new RosterWorld();
    private final UUID minji = world.people.get(0);
    private final UUID seoyeon = world.people.get(1);

    // ---- 만들기 ----

    @Test
    void createsGuestsWithTheirPairsAndCountsThemInTheRosterLimit() {
        Roster roster = world.create.create(
                world.owner,
                world.teamId,
                lightWith(
                        List.of(minji),
                        List.of(guest("유진"), guest(" 다은 ")),
                        List.of(
                                new GuestPairInput(
                                        PairKind.TOGETHER,
                                        GuestPairInput.Person.guest("유진"),
                                        GuestPairInput.Person.account(minji),
                                        null,
                                        null,
                                        null),
                                new GuestPairInput(
                                        PairKind.APART,
                                        GuestPairInput.Person.guest("유진"),
                                        GuestPairInput.Person.guest("다은"),
                                        null,
                                        null,
                                        false))));

        RosterSnapshot snapshot = world.view.get(world.owner, roster.id());
        RosterMember yujin = guestNamed(snapshot, "유진");
        RosterMember daeun = guestNamed(snapshot, "다은");
        assertThat(snapshot.members()).hasSize(3);
        assertThat(yujin.accountId()).isNull();
        assertThat(yujin.personId()).isEqualTo(yujin.memberId());
        assertThat(snapshot.roster().rules().pairs())
                .containsExactly(
                        new Pair(
                                PairKind.TOGETHER,
                                yujin.memberId(),
                                world.member(roster.id(), minji),
                                null,
                                null,
                                true),
                        new Pair(PairKind.APART, yujin.memberId(), daeun.memberId(), null, null, false));
        assertThat(snapshot.accounts().accountOf()).containsOnlyKeys(world.member(roster.id(), minji));
        assertThat(snapshot.accounts().userIdOf(yujin.memberId())).isEqualTo(yujin.memberId());

        List<GuestInput> many = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            many.add(guest("임시 " + i));
        }
        assertThatThrownBy(() ->
                        world.create.create(world.owner, world.teamId, lightWith(List.of(minji), many, List.of())))
                .as("임시 멤버도 근무표 20명 상한에 든다")
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.MEMBER_LIMIT));
    }

    @Test
    void refusesBadOrDuplicateGuestNamesAndPairsWithoutAGuestAtCreation() {
        assertThatThrownBy(() -> create(List.of(minji), List.of(guest("유진"), guest("유진 ")), List.of()))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.DUPLICATE_GUEST_NAME));
        assertThatThrownBy(() -> create(List.of(minji), List.of(guest("  ")), List.of()))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.GUEST_NAME_BLANK));
        assertThatThrownBy(() -> create(List.of(minji), List.of(guest("가".repeat(21))), List.of()))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.GUEST_NAME_TOO_LONG));
        assertThatThrownBy(() -> create(
                        List.of(minji, seoyeon),
                        List.of(guest("유진")),
                        List.of(new GuestPairInput(
                                PairKind.APART,
                                GuestPairInput.Person.account(minji),
                                GuestPairInput.Person.account(seoyeon),
                                null,
                                null,
                                null))))
                .as("회원끼리 짝은 근무 규칙에서 정한다")
                .isInstanceOfSatisfying(InvalidRuleBookException.class, e -> assertThat(e.reason())
                        .isEqualTo(InvalidRuleBookException.Reason.INVALID_PAIR));
        assertThatThrownBy(() -> create(
                        List.of(minji),
                        List.of(guest("유진")),
                        List.of(new GuestPairInput(
                                PairKind.APART,
                                GuestPairInput.Person.guest("유진"),
                                GuestPairInput.Person.account(seoyeon),
                                null,
                                null,
                                null))))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.NOT_ROSTER_MEMBER));
    }

    // ---- 넣기·고치기·빼기 ----

    @Test
    void addsEditsAndRemovesAGuestBeforePublishWithTheirCellsAndPairs() {
        Roster roster = world.create.create(world.owner, world.teamId, world.lightRoster(List.of(minji, seoyeon)));
        RosterMember yujin = world.members.addGuest(world.owner, roster.id(), guest("유진"));
        world.members.replaceGuestPairs(
                world.owner,
                roster.id(),
                List.of(new GuestPairInput(
                        PairKind.TOGETHER,
                        GuestPairInput.Person.member(yujin.memberId()),
                        GuestPairInput.Person.account(minji),
                        null,
                        null,
                        null)));

        assertThatThrownBy(() -> world.members.addGuest(world.owner, roster.id(), guest("유진")))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.DUPLICATE_GUEST_NAME));
        assertThatThrownBy(() -> world.members.addGuest(minji, roster.id(), guest("다은")))
                .isInstanceOf(FixedRosterTeams.NotOwner.class);

        RosterMember renamed = world.members.editGuest(
                world.owner, roster.id(), yujin.memberId(), new GuestInput("김유진", List.of(BARISTA), 3));
        assertThat(renamed.memberId()).isEqualTo(yujin.memberId());
        assertThat(renamed.guestName()).isEqualTo("김유진");
        assertThat(renamed.weeklyMaxDays()).isEqualTo(3);
        assertThatThrownBy(() -> world.members.editGuest(
                        world.owner, roster.id(), world.member(roster.id(), minji), guest("민지")))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.NOT_GUEST));

        world.start.start(world.owner, roster.id());
        paint(roster, yujin.memberId(), RosterWorld.DEC_1);
        world.members.removeGuest(world.owner, roster.id(), yujin.memberId());

        RosterSnapshot after = world.view.get(world.owner, roster.id());
        assertThat(after.guests()).isEmpty();
        assertThat(after.assignments()).noneMatch(cell -> cell.memberId().equals(yujin.memberId()));
        assertThat(after.roster().rules().pairs()).as("그 사람이 든 짝도 사라진다").isEmpty();
    }

    @Test
    void removingAGuestFromAPublishedRosterKeepsTheirPastCellsAsALeftRow() {
        Roster roster = world.create.create(world.owner, world.teamId, world.lightRoster(List.of(minji, seoyeon)));
        RosterMember yujin = world.members.addGuest(world.owner, roster.id(), guest("유진"));
        world.start.start(world.owner, roster.id());
        paint(roster, yujin.memberId(), RosterWorld.DEC_1);
        paint(roster, yujin.memberId(), DEC_12);
        publish(roster);
        world.clock.set(Instant.parse("2026-12-05T03:00:00Z"));

        world.members.removeGuest(world.owner, roster.id(), yujin.memberId());

        RosterSnapshot draft = world.view.get(world.owner, roster.id());
        RosterMember left = draft.member(yujin.memberId()).orElseThrow();
        assertThat(left.left()).isTrue();
        assertThat(left.removed()).isTrue();
        assertThat(left.guestName()).isEqualTo("유진");
        assertThat(draft.assignments())
                .filteredOn(cell -> cell.memberId().equals(yujin.memberId()))
                .extracting(RosterAssignment::date)
                .containsExactly(RosterWorld.DEC_1);
        assertThat(world.announced.getLast().notices())
                .as("임시 멤버에게는 \"빠졌어요\"가 없다")
                .extracting(RosterNotice::userId)
                .doesNotContain(yujin.memberId());

        RosterMember back = world.members.addGuest(world.owner, roster.id(), guest("유진"));
        assertThat(back.memberId()).as("같은 이름이면 빠진 줄을 되살린다").isEqualTo(yujin.memberId());
        assertThat(back.left()).isFalse();
    }

    @Test
    void guestPairsReplaceOnlyPairsWithAGuestAndRespectThePairLimit() {
        Pair accounts = new Pair(PairKind.APART, minji, seoyeon, null, null, true);
        RosterTemplate paired = RosterTemplate.create(
                world.teamId,
                world.owner,
                "짝",
                com.jaeychoi.omnime.domain.roster.rules.RuleBook.of(
                        world.light.body().positions(),
                        world.light.body().shifts(),
                        world.light.body().demand(),
                        world.light.body().holidayMode(),
                        null,
                        List.of(accounts)),
                RosterWorld.NOW);
        world.templates.insert(paired);
        Roster roster = world.create.create(
                world.owner, world.teamId, withTemplate(world.lightRoster(List.of(minji, seoyeon)), paired));
        RosterMember yujin = world.members.addGuest(world.owner, roster.id(), guest("유진"));
        RosterMember daeun = world.members.addGuest(world.owner, roster.id(), guest("다은"));
        UUID m = world.member(roster.id(), minji);
        UUID s = world.member(roster.id(), seoyeon);

        world.members.replaceGuestPairs(
                world.owner,
                roster.id(),
                List.of(
                        pair(GuestPairInput.Person.member(yujin.memberId()), GuestPairInput.Person.account(minji)),
                        pair(GuestPairInput.Person.member(daeun.memberId()), GuestPairInput.Person.member(s))));
        List<Pair> after = world.members.replaceGuestPairs(
                world.owner,
                roster.id(),
                List.of(pair(GuestPairInput.Person.member(daeun.memberId()), GuestPairInput.Person.account(seoyeon))));

        assertThat(after)
                .containsExactly(
                        new Pair(PairKind.APART, m, s, null, null, true),
                        new Pair(PairKind.APART, daeun.memberId(), s, null, null, true));
        assertThatThrownBy(() -> world.members.replaceGuestPairs(
                        world.owner,
                        roster.id(),
                        List.of(pair(GuestPairInput.Person.account(minji), GuestPairInput.Person.member(s)))))
                .isInstanceOfSatisfying(InvalidRuleBookException.class, e -> assertThat(e.reason())
                        .isEqualTo(InvalidRuleBookException.Reason.INVALID_PAIR));
        assertThatThrownBy(() -> world.members.replaceGuestPairs(
                        world.owner,
                        roster.id(),
                        List.of(pair(
                                GuestPairInput.Person.member(yujin.memberId()),
                                GuestPairInput.Person.account(world.people.get(5))))))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.NOT_ROSTER_MEMBER));
        List<GuestPairInput> many = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            many.add(new GuestPairInput(
                    PairKind.TOGETHER,
                    GuestPairInput.Person.member(yujin.memberId()),
                    GuestPairInput.Person.account(minji),
                    RosterWorld.DEC_1.plusDays(i),
                    RosterWorld.DEC_1.plusDays(i),
                    true));
        }
        assertThatThrownBy(() -> world.members.replaceGuestPairs(world.owner, roster.id(), many))
                .as("회원끼리 짝 1개 + 20개")
                .isInstanceOfSatisfying(InvalidRuleBookException.class, e -> assertThat(e.reason())
                        .isEqualTo(InvalidRuleBookException.Reason.TOO_MANY_PAIRS));
    }

    @Test
    void reCopyingTemplatePairsStopsAtThePairLimit() {
        RosterTemplate paired = RosterTemplate.create(
                world.teamId,
                world.owner,
                "짝",
                com.jaeychoi.omnime.domain.roster.rules.RuleBook.of(
                        world.light.body().positions(),
                        world.light.body().shifts(),
                        world.light.body().demand(),
                        world.light.body().holidayMode(),
                        null,
                        List.of(new Pair(PairKind.APART, minji, seoyeon, null, null, true))),
                RosterWorld.NOW);
        world.templates.insert(paired);
        Roster roster =
                world.create.create(world.owner, world.teamId, withTemplate(world.lightRoster(List.of(minji)), paired));
        RosterMember yujin = world.members.addGuest(world.owner, roster.id(), guest("유진"));
        List<GuestPairInput> full = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            full.add(new GuestPairInput(
                    PairKind.TOGETHER,
                    GuestPairInput.Person.member(yujin.memberId()),
                    GuestPairInput.Person.account(minji),
                    RosterWorld.DEC_1.plusDays(i),
                    RosterWorld.DEC_1.plusDays(i),
                    true));
        }
        world.members.replaceGuestPairs(world.owner, roster.id(), full);

        world.members.put(world.owner, roster.id(), world.barista(seoyeon));

        assertThat(world.view.get(world.owner, roster.id()).roster().rules().pairs())
                .as("상한이 차 있으면 근무 규칙의 짝을 더 담지 않는다")
                .hasSize(20)
                .noneMatch(pair -> pair.involves(world.member(roster.id(), seoyeon)));
    }

    // ---- 게시·칸 ----

    @Test
    void guestCellsArePublishedWithoutACalendarScheduleOrANotice() {
        Roster roster = world.create.create(world.owner, world.teamId, world.lightRoster(List.of(minji, seoyeon)));
        RosterMember yujin = world.members.addGuest(world.owner, roster.id(), guest("유진"));
        world.start.start(world.owner, roster.id());
        paint(roster, yujin.memberId(), RosterWorld.DEC_1);
        paint(roster, minji, DEC_3);

        publish(roster);

        RosterSnapshot published = world.rosters.publishedSnapshot(roster.id()).orElseThrow();
        assertThat(published.assignments())
                .extracting(RosterAssignment::memberId)
                .contains(yujin.memberId(), world.member(roster.id(), minji));
        assertThat(world.calendar.live.values()).singleElement().satisfies(entry -> assertThat(entry.userId())
                .isEqualTo(minji));
        assertThat(world.announced.getLast().notices())
                .extracting(RosterNotice::userId)
                .containsExactlyInAnyOrder(minji, seoyeon);

        world.editCells.applyPublished(
                world.owner,
                roster.id(),
                new com.jaeychoi.omnime.domain.roster.check.CellChange(
                        List.of(RosterAssignment.manual(yujin.memberId(), RosterWorld.DEC_1, OPEN, BARISTA)),
                        List.of(RosterAssignment.manual(yujin.memberId(), DEC_12, OPEN, BARISTA))),
                true);

        assertThat(world.rosters.publishedSnapshot(roster.id()).orElseThrow().assignments())
                .anyMatch(cell ->
                        cell.memberId().equals(yujin.memberId()) && cell.date().equals(DEC_12));
        assertThat(world.calendar.live).as("임시 멤버의 칸 바꾸기도 일정을 만들지 않는다").hasSize(1);
    }

    @Test
    void askingAndSwappingNeverTargetAGuest() {
        Roster roster = world.create.create(world.owner, world.teamId, world.lightRoster(List.of(minji, seoyeon)));
        RosterMember yujin = world.members.addGuest(world.owner, roster.id(), guest("유진"));
        world.start.start(world.owner, roster.id());
        paint(roster, minji, DEC_12);
        paint(roster, yujin.memberId(), DEC_3);

        assertThatThrownBy(() -> world.ask.ask(
                        world.owner, roster.id(), new NewAsk(yujin.memberId(), RosterWorld.DEC_1, OPEN, BARISTA)))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.NOT_ROSTER_MEMBER));

        publish(roster);
        List<SwapCandidate> give = world.requestSwap
                .candidates(minji, roster.id(), DEC_12, OPEN, SwapKind.GIVE)
                .candidates();
        List<SwapCandidate> swap = world.requestSwap
                .candidates(minji, roster.id(), DEC_12, OPEN, SwapKind.SWAP)
                .candidates();

        assertThat(give).extracting(SwapCandidate::userId).containsExactly(seoyeon);
        assertThat(swap).extracting(SwapCandidate::userId).doesNotContain(yujin.memberId());
        assertThatThrownBy(() -> world.requestSwap.request(
                        minji,
                        roster.id(),
                        new RequestRosterSwap.NewSwap(SwapKind.GIVE, DEC_12, OPEN, yujin.memberId(), null, null, null)))
                .isInstanceOfSatisfying(InvalidRosterSwapException.class, e -> assertThat(e.reason())
                        .isEqualTo(InvalidRosterSwapException.Reason.INVALID_TARGET));
        assertThatThrownBy(() -> world.requestSwap.request(
                        minji,
                        roster.id(),
                        new RequestRosterSwap.NewSwap(
                                SwapKind.SWAP, DEC_12, OPEN, yujin.memberId(), DEC_3, OPEN, null)))
                .isInstanceOfSatisfying(InvalidRosterSwapException.class, e -> assertThat(e.reason())
                        .isEqualTo(InvalidRosterSwapException.Reason.INVALID_TARGET));
    }

    // ---- 신청 ----

    @Test
    void theOwnerEntersAGuestsRequestOnlyWhileRequestsAreOpen() {
        Roster roster = world.create.create(
                world.owner,
                world.teamId,
                new NewRoster(
                        "신청 근무표",
                        RosterWorld.DEC_1,
                        RosterWorld.DEC_1.plusDays(13),
                        RosterMode.REQUESTS,
                        world.light.id(),
                        DEADLINE,
                        List.of(world.barista(minji), world.barista(seoyeon)),
                        List.of(),
                        null,
                        null,
                        null,
                        SEOUL,
                        List.of(guest("유진")),
                        List.of()));
        UUID yujin = guestNamed(world.view.get(world.owner, roster.id()), "유진").memberId();
        RequestInput unavailable =
                new RequestInput(List.of(new RequestDay(DEC_3, RequestKind.UNAVAILABLE, null)), null, "주말만 돼요");

        assertThatThrownBy(() -> world.submit.submitForGuest(world.owner, roster.id(), yujin, unavailable))
                .as("신청을 열기 전")
                .isInstanceOfSatisfying(RosterStateException.class, e -> assertThat(e.reason())
                        .isEqualTo(RosterStateException.Reason.REQUESTS_CLOSED));
        world.window.open(world.owner, roster.id());
        assertThat(world.requestNotices)
                .as("임시 멤버는 여는 알림을 받지 않는다")
                .containsExactlyInAnyOrder("opened:" + minji, "opened:" + seoyeon);

        assertThatThrownBy(() -> world.submit.submitForGuest(minji, roster.id(), yujin, unavailable))
                .isInstanceOf(FixedRosterTeams.NotOwner.class);
        assertThatThrownBy(() -> world.submit.submitForGuest(
                        world.owner, roster.id(), world.member(roster.id(), minji), unavailable))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.NOT_GUEST));
        assertThatThrownBy(() -> world.submit.submitForGuest(
                        world.owner,
                        roster.id(),
                        yujin,
                        new RequestInput(
                                List.of(new RequestDay(DEC_3.plusDays(30), RequestKind.OFF_WISH, null)), null, null)))
                .as("멤버의 신청과 같은 검사")
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.DATE_OUTSIDE_PERIOD));

        world.submit.submitForGuest(world.owner, roster.id(), yujin, unavailable);

        RequestStatus status = world.requestStatus.status(world.owner, roster.id());
        assertThat(status.members()).hasSize(3);
        assertThat(status.submittedCount()).as("임시 멤버는 보낸 수에 세지 않는다").isZero();
        assertThat(status.accountCount()).isEqualTo(2);
        assertThat(world.requestStatus.of(world.owner, roster.id(), yujin).note())
                .isEqualTo("주말만 돼요");
        Candidate guestCandidate =
                world.check.candidates(world.owner, roster.id(), DEC_3, OPEN, BARISTA).candidates().stream()
                        .filter(candidate -> candidate.memberId().equals(yujin))
                        .findFirst()
                        .orElseThrow();
        assertThat(guestCandidate.kind()).isEqualTo(CandidateKind.CANNOT);
        assertThat(guestCandidate.askable()).as("물어볼 사람이 없다").isFalse();

        world.requestNotices.clear();
        assertThat(world.window.remind(world.owner, roster.id())).isEqualTo(2);
        assertThat(world.requestNotices).noneMatch(line -> line.endsWith(yujin.toString()));

        world.clock.set(DEADLINE);
        assertThatThrownBy(() -> world.submit.submitForGuest(world.owner, roster.id(), yujin, unavailable))
                .isInstanceOfSatisfying(RosterStateException.class, e -> assertThat(e.reason())
                        .isEqualTo(RosterStateException.Reason.REQUESTS_CLOSED));
    }

    // ---- 도움 ----

    private static GuestInput guest(String name) {
        return new GuestInput(name, List.of(BARISTA), null);
    }

    private static GuestPairInput pair(GuestPairInput.Person first, GuestPairInput.Person second) {
        return new GuestPairInput(PairKind.APART, first, second, null, null, null);
    }

    private static RosterMember guestNamed(RosterSnapshot snapshot, String name) {
        return snapshot.guests().stream()
                .filter(member -> member.guestName().equals(name))
                .findFirst()
                .orElseThrow();
    }

    private Roster create(List<UUID> members, List<GuestInput> guests, List<GuestPairInput> pairs) {
        return world.create.create(world.owner, world.teamId, lightWith(members, guests, pairs));
    }

    private NewRoster lightWith(List<UUID> members, List<GuestInput> guests, List<GuestPairInput> pairs) {
        NewRoster base = world.lightRoster(members);
        return new NewRoster(
                base.title(),
                base.startDate(),
                base.endDate(),
                base.mode(),
                base.templateId(),
                base.requestDeadline(),
                base.members(),
                base.dayDemands(),
                null,
                null,
                null,
                null,
                guests,
                pairs);
    }

    private static NewRoster withTemplate(NewRoster base, RosterTemplate template) {
        return new NewRoster(
                base.title(),
                base.startDate(),
                base.endDate(),
                base.mode(),
                template.id(),
                base.requestDeadline(),
                base.members(),
                base.dayDemands());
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
