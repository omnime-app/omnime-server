package com.jaeychoi.omnime.domain.roster.check;

import static com.jaeychoi.omnime.domain.roster.RosterFixtures.BARISTA;
import static com.jaeychoi.omnime.domain.roster.RosterFixtures.CASHIER;
import static com.jaeychoi.omnime.domain.roster.RosterFixtures.CLOSE;
import static com.jaeychoi.omnime.domain.roster.RosterFixtures.OPEN;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.roster.MemberJoin;
import com.jaeychoi.omnime.domain.roster.PublishedNeighbours;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterFixtures;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.rules.Condition;
import com.jaeychoi.omnime.domain.roster.rules.ConditionType;
import com.jaeychoi.omnime.domain.roster.rules.Pair;
import com.jaeychoi.omnime.domain.roster.rules.PairKind;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;

/**
 * 바꾼 뒤 모양({@link RosterRules#evaluateChange}) — 게시된 칸에 바꿈을 얹고 바뀐 사람들만 다시 센다. 근무표는 2026-12-07(월)~13(일) 한
 * 주, 반드시: 최대 연속 3일 · 휴식 11시간 · 하루 한 근무.
 */
class RosterRulesChangeTest {

    private static final LocalDate MON = LocalDate.of(2026, 12, 7);
    private static final LocalDate SUN = MON.plusDays(6);
    private static final UUID MINJI = UUID.randomUUID();
    private static final UUID SEOYEON = UUID.randomUUID();
    private static final UUID HAEUN = UUID.randomUUID();
    private static final RuleBook RULES = RosterFixtures.cafe(
            List.of(
                    new Condition(ConditionType.MAX_CONSECUTIVE_DAYS, 3, true),
                    new Condition(ConditionType.MIN_REST_HOURS, 11, true),
                    new Condition(ConditionType.ONE_SHIFT_PER_DAY, null, true)),
            List.of());

    @Test
    void onlyNewViolationsOfTheChangedPeopleCount() {
        // 하은은 바꾸기 전부터 4일 연속(어김)이다.
        List<RosterAssignment> published = List.of(
                open(HAEUN, MON),
                open(HAEUN, MON.plusDays(1)),
                open(HAEUN, MON.plusDays(2)),
                open(HAEUN, MON.plusDays(3)),
                open(MINJI, MON.plusDays(5)));
        RosterRules rules = rules(RULES, published, PublishedNeighbours.NONE);

        assertThat(rules.evaluateChange(published, give(open(MINJI, MON.plusDays(5)), SEOYEON)))
                .as("바뀌지 않는 하은의 어김은 이 바꿈 때문이 아니다")
                .isEmpty();
        assertThat(rules.evaluateChange(published, give(open(HAEUN, MON.plusDays(3)), MINJI)))
                .as("하은은 3일로 줄고 민지는 목·토 — 새 어김이 없다")
                .isEmpty();
    }

    @Test
    void reportsTheNewViolationWithItsNumbers() {
        List<RosterAssignment> published = List.of(close(SEOYEON, MON.plusDays(2)), open(MINJI, MON.plusDays(3)));
        RosterRules rules = rules(RULES, published, PublishedNeighbours.NONE);

        // 서연이 수요일 마감 다음 날(목) 오픈을 맡는다 — 휴식 8시간.
        List<ConditionViolation> found = rules.evaluateChange(
                published,
                new CellChange(List.of(open(MINJI, MON.plusDays(3))), List.of(open(SEOYEON, MON.plusDays(3)))));

        assertThat(found).singleElement().satisfies(violation -> {
            assertThat(violation.kind()).isEqualTo(ViolationKind.MIN_REST_HOURS);
            assertThat(violation.memberIds()).containsExactly(SEOYEON);
            assertThat(violation.limit()).isEqualTo(11);
            assertThat(violation.actual()).isEqualTo(8);
        });
    }

    @Test
    void countsAcrossTheRosterBoundaryAndPairsAndPositions() {
        // 다른 게시된 근무표에서 서연이 지난 금·토·일에 근무했다 — 월요일 오픈을 맡으면 연속 4일.
        PublishedNeighbours before = new PublishedNeighbours(
                List.of(
                        new PublishedNeighbours.Shift(UUID.randomUUID(), SEOYEON, MON.minusDays(3), RULES.shift(OPEN)),
                        new PublishedNeighbours.Shift(UUID.randomUUID(), SEOYEON, MON.minusDays(2), RULES.shift(OPEN)),
                        new PublishedNeighbours.Shift(UUID.randomUUID(), SEOYEON, MON.minusDays(1), RULES.shift(OPEN))),
                Map.of());
        List<RosterAssignment> published = List.of(open(MINJI, MON));
        RosterRules boundary = rules(RULES, published, before);
        RuleBook apart = RosterFixtures.cafe(
                List.of(new Condition(ConditionType.ONE_SHIFT_PER_DAY, null, true)),
                List.of(new Pair(PairKind.APART, SEOYEON, HAEUN, null, null, true)));
        List<RosterAssignment> withHaeun = List.of(open(MINJI, MON), open(HAEUN, MON));

        assertThat(boundary.evaluateChange(published, give(open(MINJI, MON), SEOYEON)))
                .extracting(ConditionViolation::kind)
                .containsExactly(ViolationKind.MAX_CONSECUTIVE_DAYS);
        assertThat(rules(apart, withHaeun, PublishedNeighbours.NONE)
                        .evaluateChange(withHaeun, give(open(MINJI, MON), SEOYEON)))
                .extracting(ConditionViolation::kind)
                .containsExactly(ViolationKind.PAIR_APART);
        assertThat(boundary.evaluateChange(
                        published,
                        new CellChange(
                                List.of(open(MINJI, MON)),
                                List.of(RosterAssignment.manual(HAEUN, MON, OPEN, CASHIER)))))
                .as("하은은 캐셔를 할 수 없다")
                .extracting(ConditionViolation::kind)
                .containsExactly(ViolationKind.POSITION_NOT_ALLOWED);
    }

    @Test
    void loadCountsTheDaysTheRunAndTheWeekAfterTheChange() {
        List<RosterAssignment> cells = List.of(
                open(SEOYEON, MON), open(SEOYEON, MON.plusDays(1)), open(SEOYEON, MON.plusDays(2)), open(MINJI, SUN));
        PublishedNeighbours before = new PublishedNeighbours(
                List.of(new PublishedNeighbours.Shift(UUID.randomUUID(), SEOYEON, MON.minusDays(1), RULES.shift(OPEN))),
                Map.of());
        RosterRules rules = rules(RULES, cells, before);

        ShiftLoad load = rules.loadOf(cells, SEOYEON, MON.plusDays(1));

        assertThat(load.workDays()).as("이 근무표만").isEqualTo(3);
        assertThat(load.consecutiveDays()).as("앞 근무표의 일요일부터 이어진다").isEqualTo(4);
        assertThat(load.weekDays()).isEqualTo(3);
        assertThat(rules.loadOf(cells, MINJI, MON).consecutiveDays())
                .as("그날 쉰다")
                .isZero();
    }

    private static CellChange give(RosterAssignment cell, UUID to) {
        return new CellChange(
                List.of(cell), List.of(RosterAssignment.manual(to, cell.date(), cell.shiftId(), cell.positionId())));
    }

    private static RosterRules rules(RuleBook book, List<RosterAssignment> cells, PublishedNeighbours neighbours) {
        List<RosterMember> members = List.of(
                new RosterMember(MINJI, MINJI, List.of(BARISTA), null, MemberJoin.START),
                new RosterMember(SEOYEON, SEOYEON, List.of(BARISTA, CASHIER), null, MemberJoin.START),
                new RosterMember(HAEUN, HAEUN, List.of(BARISTA), null, MemberJoin.START));
        return new RosterRules(new RosterSheet(MON, SUN, book, members, List.of(), cells, Set.of(), neighbours));
    }

    private static RosterAssignment open(UUID userId, LocalDate date) {
        return RosterAssignment.manual(userId, date, OPEN, BARISTA);
    }

    private static RosterAssignment close(UUID userId, LocalDate date) {
        return RosterAssignment.manual(userId, date, CLOSE, BARISTA);
    }
}
