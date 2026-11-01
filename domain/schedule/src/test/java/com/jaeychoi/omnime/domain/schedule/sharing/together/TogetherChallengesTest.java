package com.jaeychoi.omnime.domain.schedule.sharing.together;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/**
 * 함께하는 챌린지의 규칙 — 기획서 1절의 월~목 그림을 그대로 옮긴다. 매일 챌린지 ‘러닝’, 공유한 사람 A, 편집 가능 B, 보기만 가능
 * V. 화 12시에 체크만 가능 C가 들어오고, 수 14시에 B가 나간다.
 */
class TogetherChallengesTest {

    private static final LocalDate MON = LocalDate.of(2026, 9, 28);
    private static final UUID A = UUID.randomUUID();
    private static final UUID B = UUID.randomUUID();
    private static final UUID C = UUID.randomUUID();
    private static final UUID V = UUID.randomUUID();
    private static final UUID CHALLENGE_CATEGORY = UUID.randomUUID();

    private final MovingClock clock = new MovingClock(at(MON.minusDays(1), 9));
    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final RecordedEvents events = new RecordedEvents();
    private final InMemoryTeamScheduleRecords teamRecords = new InMemoryTeamScheduleRecords();
    private final InMemoryTogetherLedger ledger = new InMemoryTogetherLedger(members);
    private final TogetherChallenges together =
            new TogetherChallenges(ledger, members, schedules, events, clock, teamRecords);
    /** 완료는 적지 않고 센다(재설계 PR-E) — 연속·달력이 읽는 완료도 같은 장부에서. */
    private final CheckedCompletions completions = new CheckedCompletions(
            ledger,
            members,
            ids -> ids.stream().flatMap(id -> schedules.findById(id).stream()).toList(),
            teamRecords);

    private final Schedule running = schedules.save(Schedule.create(A, dailyChallenge()));

    {
        members.clock = clock;
        members.categoryTypes.put(CHALLENGE_CATEGORY, "CHALLENGE");
        members.join(running.id(), B, ScheduleRole.EDITOR);
        members.join(running.id(), V, ScheduleRole.VIEWER);
    }

    @Test
    void countsEachOccurrenceWithThePeopleWhoWereThereThatDay() {
        assertThat(together.isTogether(running)).isTrue();

        clock.set(at(MON, 8));
        together.check(running, MON, A);
        assertThat(completedOn(MON)).as("1/2 — B hasn't").isFalse();
        together.check(running, MON, B);
        assertThat(completedOn(MON)).as("2/2 — the viewer is never counted").isTrue();

        clock.set(at(MON.plusDays(1), 12));
        members.join(running.id(), C, ScheduleRole.CHECKER);
        together.check(running, MON.plusDays(1), A);
        together.check(running, MON.plusDays(1), B);
        assertThat(completedOn(MON.plusDays(1)))
                .as("C came in after Tuesday's occurrence began, so Tuesday is A and B")
                .isTrue();

        clock.set(at(MON.plusDays(2), 9));
        together.check(running, MON.plusDays(2), A);
        together.check(running, MON.plusDays(2), C);
        assertThat(completedOn(MON.plusDays(2))).as("2/3 — B is still in").isFalse();
        clock.set(at(MON.plusDays(2), 14));
        members.remove(running.id(), B);
        together.settleOpen(A, running.id());
        assertThat(completedOn(MON.plusDays(2)))
                .as("B left before Wednesday ended, so Wednesday is A and C")
                .isTrue();

        clock.set(at(MON.plusDays(3), 9));
        together.check(running, MON.plusDays(3), A);
        together.check(running, MON.plusDays(3), C);
        assertThat(completedOn(MON.plusDays(3))).isTrue();

        List<TogetherDay> days = together.viewsOf(List.of(running), A, MON, MON.plusDays(3))
                .get(running.id())
                .days();
        assertThat(days)
                .as("finished days keep the people of that day")
                .extracting(TogetherDay::checked, TogetherDay::of)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(2, 2),
                        org.assertj.core.groups.Tuple.tuple(2, 2),
                        org.assertj.core.groups.Tuple.tuple(2, 2),
                        org.assertj.core.groups.Tuple.tuple(2, 2));
    }

    @Test
    void takesTheCompletionBackWhenSomeoneUnchecks() {
        clock.set(at(MON, 8));
        together.check(running, MON, A);
        together.check(running, MON, B);

        together.uncheck(running, MON, B);

        assertThat(completedOn(MON)).isFalse();
        TogetherDay mine = together.viewsOf(List.of(running), A, MON, MON)
                .get(running.id())
                .days()
                .getFirst();
        assertThat(mine).isEqualTo(new TogetherDay(MON, 1, 2, true));
    }

    @Test
    void tellsTheOthersWhoDidItAndEveryoneWhenAllDid() {
        clock.set(at(MON, 8));
        together.check(running, MON, A);
        together.check(running, MON, B);

        assertThat(events.log)
                .containsExactly("checked " + A + " waiting [" + B + "]", "completed [" + A + ", " + B + "]");
    }

    @Test
    void remindsOnlyWhoIsLeftAndOnlyAfterSomeoneDid() {
        clock.set(at(MON, 8));
        assertThat(together.waitingToday(A, running.id()))
                .as("nobody did it yet")
                .isEmpty();

        together.check(running, MON, A);

        TogetherChallenges.Waiting waiting =
                together.waitingToday(A, running.id()).orElseThrow();
        assertThat(waiting.waiting()).containsExactly(B);
        assertThat(waiting.checked()).isEqualTo(1);
        assertThat(waiting.of()).isEqualTo(2);
        assertThat(waiting.allDay()).isTrue();
    }

    @Test
    void aChallengeSharedOnlyWithViewersIsNotTogether() {
        Schedule solo = schedules.save(Schedule.create(A, dailyChallenge()));
        members.join(solo.id(), V, ScheduleRole.VIEWER);

        assertThat(together.isTogether(solo)).isFalse();
    }

    @Test
    void someoneWhoSkippedAnOccurrenceIsNotCountedForThatOccurrenceOnly() {
        teamRecords.skip(running.id(), B, MON);

        clock.set(at(MON, 8));
        together.check(running, MON, A);
        assertThat(completedOn(MON)).as("1/1 — B skipped Monday").isTrue();
        assertThat(together.viewsOf(List.of(running), A, MON, MON)
                        .get(running.id())
                        .days())
                .singleElement()
                .satisfies(day -> assertThat(day.of()).isEqualTo(1));

        clock.set(at(MON.plusDays(1), 8));
        together.check(running, MON.plusDays(1), A);
        assertThat(completedOn(MON.plusDays(1)))
                .as("1/2 — B is back on Tuesday")
                .isFalse();
    }

    private boolean completedOn(LocalDate date) {
        return completions
                .datesIn(List.of(running.id()), date, date)
                .getOrDefault(running.id(), List.of())
                .contains(date);
    }

    private static Instant at(LocalDate date, int hour) {
        return date.atTime(hour, 0).toInstant(ZoneOffset.UTC);
    }

    private static NewSchedule dailyChallenge() {
        OffsetDateTime start = MON.atStartOfDay().atOffset(ZoneOffset.UTC);
        return new NewSchedule(
                "러닝",
                null,
                start,
                start.plusDays(1),
                true,
                "UTC",
                null,
                null,
                CHALLENGE_CATEGORY,
                List.of(),
                ScheduleRecurrence.DAILY,
                null,
                null,
                List.of());
    }

    private static final class RecordedEvents implements TogetherEvents {

        private final List<String> log = new ArrayList<>();

        @Override
        public void checked(
                Schedule schedule, LocalDate date, UUID actor, List<UUID> checkedInOrder, List<UUID> waiting) {
            log.add("checked " + actor + " waiting " + waiting);
        }

        @Override
        public void completed(Schedule schedule, LocalDate date, List<UUID> participants) {
            log.add("completed " + participants);
        }
    }

    private static final class MovingClock extends Clock {

        private Instant now;

        private MovingClock(Instant now) {
            this.now = now;
        }

        void set(Instant to) {
            now = to;
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
