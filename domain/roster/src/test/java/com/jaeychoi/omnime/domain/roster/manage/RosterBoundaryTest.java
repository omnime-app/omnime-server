package com.jaeychoi.omnime.domain.roster.manage;

import static com.jaeychoi.omnime.domain.roster.RosterFixtures.BARISTA;
import static com.jaeychoi.omnime.domain.roster.RosterFixtures.NIGHT;
import static com.jaeychoi.omnime.domain.roster.RosterFixtures.OPEN;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterFixtures;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.check.ConditionViolation;
import com.jaeychoi.omnime.domain.roster.check.RosterPrecheck;
import com.jaeychoi.omnime.domain.roster.check.ViolationKind;
import com.jaeychoi.omnime.domain.roster.rules.Condition;
import com.jaeychoi.omnime.domain.roster.rules.ConditionType;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplate;

/**
 * 근무표 경계(서버 설계 2절) — 같은 모임의 <b>게시된</b> 앞뒤 근무표에서 같은 사람이 한 근무를 이어 센다. 연속 근무는 앞 근무표의 마지막
 * 날들에서 이어지고, 한 주는 월~일 전체, 한 달 야간은 그 달 전체다. 어김은 이번 근무표의 칸으로만 알린다. 다듬는 중인 근무표는 세지 않는다.
 */
class RosterBoundaryTest {

    private static final LocalDate DEC_7 = LocalDate.of(2026, 12, 7);

    private final RosterWorld world = new RosterWorld();
    private final UUID minji = world.people.get(0);
    private final UUID seoyeon = world.people.get(1);

    @Test
    void consecutiveDaysContinueFromThePreviousPublishedRoster() {
        Roster first = light("12월 1~14일", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 14));
        for (int day = 11; day <= 14; day++) {
            paint(first, minji, LocalDate.of(2026, 12, day), OPEN);
        }
        Roster second = light("12월 15~31일", LocalDate.of(2026, 12, 15), LocalDate.of(2026, 12, 31));
        paint(second, minji, LocalDate.of(2026, 12, 15), OPEN);
        paint(second, minji, LocalDate.of(2026, 12, 16), OPEN);

        assertThat(kinds(second)).as("앞 근무표가 다듬는 중이면 잇지 않는다").doesNotContain(ViolationKind.MAX_CONSECUTIVE_DAYS);

        publish(first);

        List<ConditionViolation> found = violations(second, ViolationKind.MAX_CONSECUTIVE_DAYS);
        assertThat(found).singleElement().satisfies(violation -> {
            assertThat(violation.actual()).isEqualTo(6);
            assertThat(violation.cells())
                    .as("이번 근무표의 칸만 알린다")
                    .extracting(cell -> cell.date())
                    .containsExactly(LocalDate.of(2026, 12, 15), LocalDate.of(2026, 12, 16));
        });
        assertThat(violations(first, ViolationKind.MAX_CONSECUTIVE_DAYS))
                .as("다듬는 중인 뒤 근무표는 앞 근무표에 세지 않는다")
                .isEmpty();
    }

    @Test
    void aWeekCountsMondayToSundayAcrossRosters() {
        Roster first = light("12월 1~9일", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 9));
        Roster second = light("12월 10~20일", LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 20));
        paint(first, minji, DEC_7, OPEN);
        paint(first, minji, DEC_7.plusDays(1), OPEN);
        paint(first, minji, DEC_7.plusDays(2), OPEN);
        publish(first);
        paint(second, minji, DEC_7.plusDays(3), OPEN);
        paint(second, minji, DEC_7.plusDays(4), OPEN);
        paint(second, minji, DEC_7.plusDays(5), OPEN);

        assertThat(violations(second, ViolationKind.WEEKLY_MAX_DAYS))
                .singleElement()
                .satisfies(violation -> {
                    assertThat(violation.actual()).isEqualTo(6);
                    assertThat(violation.cells()).hasSize(3);
                });
        RosterPrecheck precheck = world.check.precheck(world.owner, second.id());
        RosterPrecheck.WeekLoad week = precheck.weeks().stream()
                .filter(load -> load.weekStart().equals(DEC_7))
                .findFirst()
                .orElseThrow();
        assertThat(week.capacity())
                .as("같은 주 앞 근무표에서 3일 일한 민지는 이번 주에 2일만 더 할 수 있다(서연 4일 + 민지 2일)")
                .isEqualTo(4 + 2);
    }

    @Test
    void monthlyNightsCountTheWholeMonthAcrossPublishedRosters() {
        RosterTemplate nights = RosterTemplate.create(
                world.teamId,
                world.owner,
                "야간 둘",
                RosterFixtures.cafe(List.of(new Condition(ConditionType.MONTHLY_MAX_NIGHTS, 2, true)), List.of()),
                RosterWorld.NOW);
        world.templates.insert(nights);
        Roster first = world.seedEditing(create("12월 1~10일", 1, 10, nights));
        paint(first, minji, LocalDate.of(2026, 12, 2), NIGHT);
        paint(first, minji, LocalDate.of(2026, 12, 6), NIGHT);
        publish(first);
        Roster second = world.seedEditing(create("12월 11~20일", 11, 20, nights));
        paint(second, minji, LocalDate.of(2026, 12, 15), NIGHT);

        assertThat(violations(second, ViolationKind.MONTHLY_MAX_NIGHTS))
                .singleElement()
                .satisfies(violation -> {
                    assertThat(violation.actual()).isEqualTo(3);
                    assertThat(violation.cells())
                            .extracting(cell -> cell.date())
                            .containsExactly(LocalDate.of(2026, 12, 15));
                });
        RosterPrecheck.NightLoad load =
                world.check.precheck(world.owner, second.id()).nights().getFirst();
        assertThat(load.month()).isEqualTo(YearMonth.of(2026, 12));
        assertThat(load.capacity()).as("민지는 이 달 야간 둘을 다 썼다 — 서연만 2").isEqualTo(2);
    }

    // ---- 돕는 것 ----

    private Roster light(String title, LocalDate start, LocalDate end) {
        Roster roster = world.create.create(
                world.owner,
                world.teamId,
                new NewRoster(
                        title,
                        start,
                        end,
                        RosterMode.DIRECT,
                        world.light.id(),
                        null,
                        List.of(world.barista(minji), world.barista(seoyeon)),
                        List.of()));
        return world.start.start(world.owner, roster.id());
    }

    private Roster create(String title, int fromDay, int toDay, RosterTemplate template) {
        return world.create.create(
                world.owner,
                world.teamId,
                new NewRoster(
                        title,
                        LocalDate.of(2026, 12, fromDay),
                        LocalDate.of(2026, 12, toDay),
                        RosterMode.DIRECT,
                        template.id(),
                        null,
                        List.of(world.barista(minji), world.barista(seoyeon)),
                        List.of()));
    }

    private void publish(Roster roster) {
        int open = world.check.warnings(world.owner, roster.id()).openWarnings();
        world.publish.publish(world.owner, roster.id(), "Asia/Seoul", open);
    }

    private void paint(Roster roster, UUID userId, LocalDate date, String shiftId) {
        world.assign.replaceDays(
                world.owner,
                roster.id(),
                List.of(new DayChange(userId, date, List.of(new DayChange.ShiftChoice(shiftId, BARISTA, false)))));
    }

    private List<ViolationKind> kinds(Roster roster) {
        return world.check.warnings(world.owner, roster.id()).violations().stream()
                .map(ConditionViolation::kind)
                .toList();
    }

    private List<ConditionViolation> violations(Roster roster, ViolationKind kind) {
        return world.check.warnings(world.owner, roster.id()).violations().stream()
                .filter(violation -> violation.kind() == kind)
                .toList();
    }
}
