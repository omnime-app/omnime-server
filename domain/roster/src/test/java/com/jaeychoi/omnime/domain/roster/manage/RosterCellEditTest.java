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
import java.util.Optional;
import java.util.UUID;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.roster.DayDemand;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.RosterStateException;
import com.jaeychoi.omnime.domain.roster.check.CellChange;
import com.jaeychoi.omnime.domain.roster.check.ViolationKind;
import com.jaeychoi.omnime.domain.roster.publish.RosterNotice;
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
import com.jaeychoi.omnime.domain.roster.swap.RequestRosterSwap.NewSwap;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.SwapKind;
import com.jaeychoi.omnime.domain.roster.swap.SwapView;
import com.jaeychoi.omnime.domain.roster.swap.ViewRosterSwaps;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplate;
import com.jaeychoi.omnime.domain.roster.view.RosterCard;

/**
 * 모임장이 말로 바꾸는 칸(Omni 근무 에이전트 Q1)과 "나에게 온 근무 바꾸기"(Q3). 12월 1~14일 근무표(서울), 오픈 07~15 · 마감 15~23, 반드시: 휴식
 * 11시간 · 하루 한 근무. 민지 12일 오픈, 서연 12일 마감, 도윤 11일 마감(12일 오픈이면 휴식 8시간), 준호는 쉰다, 유나는 캐셔만, 소라는 12일
 * "안 돼요".
 */
class RosterCellEditTest {

    private static final String SEOUL = "Asia/Seoul";
    private static final LocalDate DEC_9 = RosterWorld.DEC_1.plusDays(8);
    private static final LocalDate DEC_11 = RosterWorld.DEC_1.plusDays(10);
    private static final LocalDate DEC_12 = RosterWorld.DEC_1.plusDays(11);
    private static final LocalDate DEC_13 = RosterWorld.DEC_1.plusDays(12);

    private final RosterWorld world = new RosterWorld();
    private final UUID minji = world.people.get(0);
    private final UUID seoyeon = world.people.get(1);
    private final UUID doyun = world.people.get(2);
    private final UUID junho = world.people.get(3);
    private final UUID yuna = world.people.get(4);
    private final UUID sora = world.people.get(5);
    private final UUID haeun = world.people.get(6);
    private final UUID outsider = world.people.get(9);

    @Test
    void onAPublishedRosterTheEditLandsOnThePublishedRevisionAndTellsOnlyTheChangedPeople() {
        Roster roster = published();
        // 모임장이 다듬던 다른 칸 — 게시하지 않았다.
        world.assign.replaceDays(world.owner, roster.id(), List.of(paint(junho, DEC_13, OPEN, BARISTA)));
        world.announced.clear();
        CellChange swap = new CellChange(
                List.of(cell(minji, DEC_12, OPEN), cell(seoyeon, DEC_12, CLOSE)),
                List.of(cell(minji, DEC_12, CLOSE), cell(seoyeon, DEC_12, OPEN)));

        CellEdit preview = world.editCells.preview(world.owner, roster.id(), swap);
        EditRosterCells.Applied applied = world.editCells.apply(world.owner, roster.id(), swap, false);

        assertThat(preview.published()).isTrue();
        assertThat(preview.violations()).isEmpty();
        assertThat(applied.published()).isTrue();
        assertThat(publishedCell(roster, minji, DEC_12))
                .hasValueSatisfying(cell -> assertThat(cell.shiftId()).isEqualTo(CLOSE));
        assertThat(publishedCell(roster, seoyeon, DEC_12))
                .hasValueSatisfying(cell -> assertThat(cell.shiftId()).isEqualTo(OPEN));
        assertThat(publishedCell(roster, junho, DEC_13)).as("다듬던 칸은 게시되지 않는다").isEmpty();
        assertThat(world.rosters.snapshot(roster.id()).orElseThrow().assignments())
                .as("다듬던 칸은 초안에 그대로, 바꾼 칸도 초안에 얹힌다")
                .anyMatch(cell ->
                        world.isAccount(cell.memberId(), junho) && cell.date().equals(DEC_13))
                .anyMatch(cell -> world.isAccount(cell.memberId(), minji)
                        && cell.date().equals(DEC_12)
                        && cell.shiftId().equals(CLOSE));
        assertThat(world.announced).singleElement().satisfies(announcement -> {
            assertThat(announcement.notices()).extracting(RosterNotice::userId).containsExactly(minji, seoyeon);
            assertThat(announcement.notices()).extracting(RosterNotice::kind).containsOnly(RosterNotice.Kind.CHANGED);
            assertThat(announcement.notices().getFirst().changes().getFirst().before())
                    .containsExactly("오픈");
            assertThat(announcement.notices().getFirst().changes().getFirst().after())
                    .containsExactly("마감");
        });
    }

    @Test
    void onAnUnpublishedRosterTheEditGoesToTheDraftOnly() {
        Roster roster = editing();
        CellChange move = new CellChange(List.of(cell(minji, DEC_12, OPEN)), List.of(cell(junho, DEC_12, OPEN)));

        EditRosterCells.Applied applied = world.editCells.apply(world.owner, roster.id(), move, false);

        assertThat(applied.published()).isFalse();
        assertThat(world.rosters.find(roster.id()).orElseThrow().isPublished()).isFalse();
        assertThat(world.rosters.snapshot(roster.id()).orElseThrow().assignments())
                .anyMatch(cell ->
                        world.isAccount(cell.memberId(), junho) && cell.date().equals(DEC_12))
                .noneMatch(cell ->
                        world.isAccount(cell.memberId(), minji) && cell.date().equals(DEC_12));
        assertThat(world.announced).isEmpty();
    }

    @Test
    void theSameRulesAsPaintingBlockTheEdit() {
        Roster roster = published();

        assertInvalid(
                () -> world.editCells.preview(
                        world.owner, roster.id(), new CellChange(List.of(), List.of(cell(outsider, DEC_12, OPEN)))),
                InvalidRosterException.Reason.NOT_ROSTER_MEMBER);
        assertInvalid(
                () -> world.editCells.preview(
                        world.owner, roster.id(), new CellChange(List.of(), List.of(cell(yuna, DEC_13, OPEN)))),
                InvalidRosterException.Reason.POSITION_NOT_ALLOWED);
        assertInvalid(
                () -> world.editCells.preview(
                        world.owner, roster.id(), new CellChange(List.of(), List.of(cell(sora, DEC_12, CLOSE)))),
                InvalidRosterException.Reason.MEMBER_UNAVAILABLE);
        assertInvalid(
                () -> world.editCells.preview(
                        world.owner, roster.id(), new CellChange(List.of(), List.of(cell(minji, DEC_12, OPEN)))),
                InvalidRosterException.Reason.DUPLICATE_CELL);
        assertState(
                () -> world.editCells.preview(
                        world.owner, roster.id(), new CellChange(List.of(cell(junho, DEC_12, OPEN)), List.of())),
                RosterStateException.Reason.CELLS_CHANGED);
        assertThatThrownBy(() -> world.editCells.preview(
                        minji, roster.id(), new CellChange(List.of(cell(minji, DEC_12, OPEN)), List.of())))
                .as("모임장만 바꾼다")
                .isNotInstanceOf(RosterStateException.class);

        world.clock.set(Instant.parse("2026-12-12T15:30:00Z"));
        assertState(
                () -> world.editCells.apply(
                        world.owner, roster.id(), new CellChange(List.of(cell(minji, DEC_12, OPEN)), List.of()), false),
                RosterStateException.Reason.DAY_PASSED);
    }

    @Test
    void anEditThatBreaksAConditionNeedsTheForcedButtonAndMarksTheCell() {
        Roster roster = published();
        CellChange give = new CellChange(List.of(cell(minji, DEC_12, OPEN)), List.of(cell(doyun, DEC_12, OPEN)));

        CellEdit preview = world.editCells.preview(world.owner, roster.id(), give);

        assertThat(preview.violations())
                .extracting(violation -> violation.kind())
                .containsExactly(ViolationKind.MIN_REST_HOURS);
        assertThatThrownBy(() -> world.editCells.apply(world.owner, roster.id(), give, false))
                .isInstanceOf(RosterEditBreaksConditionsException.class);
        assertThat(publishedCell(roster, minji, DEC_12)).as("막히면 아무것도 쓰지 않는다").isPresent();

        world.editCells.apply(world.owner, roster.id(), give, true);

        assertThat(publishedCell(roster, doyun, DEC_12))
                .hasValueSatisfying(cell -> assertThat(cell.forced()).isTrue());
    }

    @Test
    void clearingACellShowsTheShortageItLeaves() {
        Roster roster = published();
        world.dayDemand.replace(world.owner, roster.id(), DEC_12, List.of(new DayDemand(DEC_12, OPEN, BARISTA, 1)));

        CellEdit preview = world.editCells.preview(
                world.owner, roster.id(), new CellChange(List.of(cell(minji, DEC_12, OPEN)), List.of()));

        assertThat(preview.shortages()).singleElement().satisfies(shortage -> {
            assertThat(shortage.date()).isEqualTo(DEC_12);
            assertThat(shortage.shiftId()).isEqualTo(OPEN);
            assertThat(shortage.required()).isEqualTo(1);
        });
    }

    // ---- 나에게 온 근무 바꾸기 ----

    @Test
    void mySwapsListWhatIMustAnswerAndWhatISentWithTheSameCountAsTheCard() {
        Roster roster = published();
        RosterSwap give = world.requestSwap.request(
                minji, roster.id(), new NewSwap(SwapKind.GIVE, DEC_12, OPEN, junho, null, null, null));
        RosterSwap call = world.requestSwap.request(
                haeun, roster.id(), new NewSwap(SwapKind.OPEN_CALL, DEC_9, OPEN, null, null, null, null));

        ViewRosterSwaps.Mine junhos = world.viewSwaps.mine(junho, world.teamId);
        ViewRosterSwaps.Mine minjis = world.viewSwaps.mine(minji, world.teamId);

        assertThat(junhos.toAnswer()).extracting(view -> view.swap().id()).containsExactly(call.id(), give.id());
        assertThat(junhos.toAnswer().getFirst().invitees())
                .as("물은 사람에게는 자기 초대 한 줄")
                .singleElement()
                .satisfies(invitee -> assertThat(invitee.userId()).isEqualTo(junho));
        assertThat(junhos.sent()).isEmpty();
        assertThat(minjis.sent()).extracting(view -> view.swap().id()).containsExactly(give.id());
        assertThat(minjis.toAnswer()).extracting(SwapView::swap).noneMatch(swap -> swap.id()
                .equals(give.id()));
        assertThat(card(junho, roster).swapsToAnswer()).isEqualTo(2);

        world.answerSwap.decline(junho, call.id());

        assertThat(world.viewSwaps.mine(junho, world.teamId).toAnswer())
                .extracting(view -> view.swap().id())
                .containsExactly(give.id());
        assertThat(card(junho, roster).swapsToAnswer()).isEqualTo(1);
        assertThat(card(world.owner, roster).swapsToAnswer())
                .as("근무할 멤버인 모임장도 센다")
                .isNotNull();
    }

    @Test
    void anInviteeBlockedWithTheRequesterIsNotAsked() {
        Roster roster = published();
        RosterSwap call = world.requestSwap.request(
                haeun, roster.id(), new NewSwap(SwapKind.OPEN_CALL, DEC_9, OPEN, null, null, null, null));
        world.block(haeun, junho);

        assertThat(world.viewSwaps.mine(junho, world.teamId).toAnswer())
                .extracting(view -> view.swap().id())
                .doesNotContain(call.id());
        assertThat(world.viewSwaps.toAnswerCount(junho, roster.id())).isZero();
    }

    // ---- 도움 ----

    /** 이 시험의 근무표 — {@link #editing}이 정한다. */
    private Roster current;

    private Roster editing() {
        Roster created = world.create.create(world.owner, world.teamId, december());
        Roster roster = world.seedEditing(created);
        current = roster;
        world.assign.replaceDays(world.owner, roster.id(), cells());
        return roster;
    }

    private Roster published() {
        Roster roster = editing();
        world.requests.replace(
                roster.id(),
                new MemberRequest(
                        world.member(roster.id(), sora),
                        List.of(new RequestDay(DEC_12, RequestKind.UNAVAILABLE, null)),
                        null,
                        null,
                        RosterWorld.NOW),
                RosterWorld.NOW);
        world.publish.publish(
                world.owner,
                roster.id(),
                SEOUL,
                world.check.warnings(world.owner, roster.id()).openWarnings());
        return world.rosters.find(roster.id()).orElseThrow();
    }

    private NewRoster december() {
        RuleBook rules = RuleBook.of(
                List.of(new Position(BARISTA, "바리스타", "바"), new Position(CASHIER, "캐셔", "캐")),
                List.of(
                        ShiftType.of(OPEN, "오픈", "D", LocalTime.of(7, 0), LocalTime.of(15, 0), 60, null, "blue"),
                        ShiftType.of(CLOSE, "마감", "E", LocalTime.of(15, 0), LocalTime.of(23, 0), 60, null, "orange")),
                List.of(new Demand(OPEN, BARISTA, 0, 0), new Demand(CLOSE, BARISTA, 0, 0)),
                HolidayMode.WEEKEND,
                List.of(
                        new Condition(ConditionType.MIN_REST_HOURS, 11, true),
                        new Condition(ConditionType.ONE_SHIFT_PER_DAY, null, true)),
                List.of());
        RosterTemplate template = RosterTemplate.create(world.teamId, world.owner, "말로 바꾸기", rules, RosterWorld.NOW);
        world.templates.insert(template);
        return new NewRoster(
                "12월 앞 근무표",
                RosterWorld.DEC_1,
                RosterWorld.DEC_1.plusDays(13),
                RosterMode.DIRECT,
                template.id(),
                null,
                List.of(
                        new MemberInput(minji, List.of(BARISTA), null),
                        new MemberInput(seoyeon, List.of(BARISTA), null),
                        new MemberInput(doyun, List.of(BARISTA), null),
                        new MemberInput(junho, List.of(BARISTA), null),
                        new MemberInput(yuna, List.of(CASHIER), null),
                        new MemberInput(sora, List.of(BARISTA), null),
                        new MemberInput(haeun, List.of(BARISTA), null),
                        new MemberInput(world.owner, List.of(BARISTA), null)),
                List.of());
    }

    private List<DayChange> cells() {
        return List.of(
                paint(minji, DEC_12, OPEN, BARISTA),
                paint(seoyeon, DEC_12, CLOSE, BARISTA),
                paint(doyun, DEC_11, CLOSE, BARISTA),
                paint(haeun, DEC_9, OPEN, BARISTA));
    }

    private Optional<RosterAssignment> publishedCell(Roster roster, UUID userId, LocalDate date) {
        return world.rosters.publishedSnapshot(roster.id()).orElseThrow().assignments().stream()
                .filter(cell ->
                        world.isAccount(cell.memberId(), userId) && cell.date().equals(date))
                .findFirst();
    }

    private RosterCard card(UUID viewer, Roster roster) {
        return world.cards.of(viewer, world.teamId).cards().stream()
                .filter(card -> card.roster().id().equals(roster.id()))
                .findFirst()
                .orElseThrow();
    }

    /** 칸은 근무 멤버 번호로 든다 — 시험의 근무표에서 그 회원의 번호로 옮긴다. 멤버가 아니면 회원 번호 그대로. */
    private RosterAssignment cell(UUID userId, LocalDate date, String shiftId) {
        UUID memberId = world.rosters
                .snapshot(current.id())
                .flatMap(snapshot -> snapshot.memberOf(userId))
                .map(com.jaeychoi.omnime.domain.roster.RosterMember::memberId)
                .orElse(userId); // 근무할 멤버가 아닌 사람 — 막히는지 본다
        return RosterAssignment.manual(memberId, date, shiftId, BARISTA);
    }

    private static DayChange paint(UUID userId, LocalDate date, String shiftId, String positionId) {
        return new DayChange(userId, date, List.of(new DayChange.ShiftChoice(shiftId, positionId, false)));
    }

    private static void assertInvalid(ThrowingCallable call, InvalidRosterException.Reason reason) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(InvalidRosterException.class, invalid -> assertThat(invalid.reason())
                        .isEqualTo(reason));
    }

    private static void assertState(ThrowingCallable call, RosterStateException.Reason reason) {
        assertThatThrownBy(call).isInstanceOfSatisfying(RosterStateException.class, state -> assertThat(state.reason())
                .isEqualTo(reason));
    }
}
