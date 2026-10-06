package com.jaeychoi.omnime.domain.schedule.conflict;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.SchedulesWithJoined;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleOccurrences;

/** 겹치는 내 일정의 경계 — 감싸기·맞닿기·길이 0·하루 종일·자정·정오·반복 회차·빼는 일정. */
class FindScheduleConflictsEdgeTest {

    /** 2026-10-05(월) 09:00 서울. */
    private static final Instant NOW = Instant.parse("2026-10-05T00:00:00Z");

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final UUID ME = UUID.randomUUID();

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final InMemoryTeamScheduleRecords records = new InMemoryTeamScheduleRecords();
    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);
    private final FindScheduleConflicts conflicts = new FindScheduleConflicts(
            new SchedulesWithJoined(schedules, schedules, members, Set.of("TODO"), records),
            new ListScheduleOccurrences(schedules, overrides, 92, records),
            members,
            92,
            Clock.fixed(NOW, ZoneOffset.UTC));

    FindScheduleConflictsEdgeTest() {
        members.teamRecords = records;
    }

    // --- 감싸기와 일부 겹침 ---

    @Test
    void aTimeThatWrapsAWholeScheduleCollidesWithIt() {
        Schedule meeting = mine("회의", at(16, 15, 0), at(16, 16, 0));

        assertThat(find(once(at(16, 11, 0), at(16, 16, 0))))
                .as("11:00~16:00은 15:00~16:00을 통째로 감싼다")
                .singleElement()
                .satisfies(conflict -> {
                    assertThat(conflict.scheduleId()).isEqualTo(meeting.id());
                    assertThat(conflict.overlapMinutes()).isEqualTo(60);
                });
        assertThat(find(once(at(16, 15, 0), at(16, 16, 0))))
                .as("같은 시간이면 당연히 겹친다")
                .singleElement()
                .satisfies(conflict -> assertThat(conflict.overlapMinutes()).isEqualTo(60));
    }

    @Test
    void aScheduleThatWrapsTheTimeCollidesWithIt() {
        mine("워크숍", at(16, 9, 0), at(16, 18, 0));

        assertThat(find(once(at(16, 11, 0), at(16, 16, 0))))
                .singleElement()
                .satisfies(conflict -> assertThat(conflict.overlapMinutes()).isEqualTo(300));
    }

    @Test
    void partialOverlapsAtTheFrontAndTheBackCollide() {
        mine("앞에 걸침", at(16, 10, 0), at(16, 12, 0));
        mine("뒤에 걸침", at(16, 15, 0), at(16, 17, 0));

        assertThat(find(once(at(16, 11, 0), at(16, 16, 0))))
                .extracting(ScheduleConflict::title, ScheduleConflict::overlapMinutes)
                .containsExactly(tuple("앞에 걸침", 60L), tuple("뒤에 걸침", 60L));
    }

    // --- 맞닿기와 길이 0 ---

    @Test
    void endEqualsStartOnEitherSideIsNotAnOverlap() {
        mine("앞", at(16, 10, 0), at(16, 11, 0));
        mine("뒤", at(16, 16, 0), at(16, 17, 0));
        mine("끝 순간", at(16, 16, 0), at(16, 16, 0));

        assertThat(find(once(at(16, 11, 0), at(16, 16, 0))))
                .as("반열린 구간 [11:00, 16:00) — 16:00에 찍은 순간도 밖이다")
                .isEmpty();
    }

    @Test
    void aMomentAtTheStartIsInside() {
        mine("시작 순간", at(16, 11, 0), at(16, 11, 0));

        assertThat(find(once(at(16, 11, 0), at(16, 16, 0))))
                .singleElement()
                .satisfies(conflict -> assertThat(conflict.overlapMinutes()).isZero());
    }

    @Test
    void aMomentTimeCollidesWithTheScheduleItFallsIn() {
        mine("회의", at(16, 15, 0), at(16, 16, 0));
        mine("다른 순간", at(16, 15, 30), at(16, 15, 30));
        mine("같은 순간", at(16, 15, 0), at(16, 15, 0));

        assertThat(find(once(at(16, 15, 0), at(16, 15, 0))))
                .as("확인하는 쪽이 순간이면 그 순간을 품은 일정과 같은 순간만 겹친다")
                .extracting(ScheduleConflict::title)
                .containsExactlyInAnyOrder("회의", "같은 순간");
        assertThat(find(once(at(16, 16, 0), at(16, 16, 0)))).as("끝 시각의 순간은 밖이다").isEmpty();
    }

    @Test
    void startingAtTheSameTimeCollides() {
        mine("같이 시작", at(16, 11, 0), at(16, 12, 0));

        assertThat(find(once(at(16, 11, 0), at(16, 16, 0))))
                .singleElement()
                .satisfies(conflict -> assertThat(conflict.overlapMinutes()).isEqualTo(60));
    }

    // --- 하루 종일 ---

    @Test
    void anAllDayTimeCoversThatDayOnlyAndNotItsTouchingNeighbours() {
        mine("전날 밤까지", at(15, 23, 0), at(16, 0, 0));
        mine("자정 넘는 밤", at(16, 23, 0), at(17, 1, 0));
        mine("다음 날 새벽", at(17, 0, 0), at(17, 1, 0));

        ConflictTimeSpec wholeDayWithoutEnd =
                new ConflictTimeSpec(at(16, 0, 0), null, true, ScheduleRecurrence.NONE, List.of(), null, "Asia/Seoul");

        assertThat(find(wholeDayWithoutEnd))
                .extracting(ScheduleConflict::title, ScheduleConflict::overlapMinutes)
                .containsExactly(tuple("자정 넘는 밤", 60L));
    }

    @Test
    void aTimedCheckCollidesWithAnAllDaySchedule() {
        mine("휴가", at(16, 0, 0), at(17, 0, 0), true);

        assertThat(find(once(at(15, 23, 0), at(16, 0, 30))))
                .singleElement()
                .satisfies(conflict -> assertThat(conflict.overlapMinutes()).isEqualTo(30));
        assertThat(find(once(at(15, 22, 0), at(16, 0, 0))))
                .as("종일 일정의 0시에 끝나는 일정은 맞닿을 뿐이다")
                .isEmpty();
        assertThat(find(once(at(17, 0, 0), at(17, 1, 0))))
                .as("끝이 다음 날 0시면 그 전날까지다")
                .isEmpty();
    }

    @Test
    void aMultiDayAllDayScheduleCoversEveryDayUpToItsEnd() {
        mine("여행", at(16, 0, 0), at(18, 0, 0), true);
        mine("긴 출장", at(20, 0, 0), at(22, 23, 59), true);

        assertThat(find(once(at(17, 12, 0), at(17, 13, 0))))
                .extracting(ScheduleConflict::title)
                .containsExactly("여행");
        assertThat(find(once(at(18, 10, 0), at(18, 11, 0))))
                .as("끝이 자정 정각이면 마지막 날은 그 전날이다")
                .isEmpty();
        assertThat(find(once(at(22, 23, 59), at(23, 0, 30))))
                .as("끝이 자정이 아니면 그날 하루 끝까지다")
                .singleElement()
                .satisfies(conflict -> {
                    assertThat(conflict.title()).isEqualTo("긴 출장");
                    assertThat(conflict.overlapMinutes()).isEqualTo(1);
                });
    }

    @Test
    void anAllDayCheckAgainstAnAllDayScheduleOnAnotherDayDoesNotCollide() {
        mine("16일 종일", at(16, 0, 0), null, true);

        ConflictTimeSpec day17 = new ConflictTimeSpec(
                at(17, 0, 0), at(18, 0, 0), true, ScheduleRecurrence.NONE, List.of(), null, "Asia/Seoul");
        ConflictTimeSpec day15To16 = new ConflictTimeSpec(
                at(15, 0, 0), at(16, 0, 0), true, ScheduleRecurrence.NONE, List.of(), null, "Asia/Seoul");
        ConflictTimeSpec day15Through16 = new ConflictTimeSpec(
                at(15, 0, 0), at(16, 12, 0), true, ScheduleRecurrence.NONE, List.of(), null, "Asia/Seoul");

        assertThat(find(day17)).isEmpty();
        assertThat(find(day15To16)).as("15일 하루뿐이다").isEmpty();
        assertThat(find(day15Through16)).as("15~16일 이틀이다").singleElement().satisfies(conflict -> assertThat(
                        conflict.overlapMinutes())
                .isEqualTo(24 * 60));
    }

    // --- 자정과 정오 ---

    @Test
    void aScheduleCrossingMidnightCollidesOnBothDays() {
        mine("야간 작업", at(16, 23, 0), at(17, 1, 0));

        assertThat(find(once(at(17, 0, 30), at(17, 2, 0)))).singleElement().satisfies(conflict -> {
            assertThat(conflict.overlapMinutes()).isEqualTo(30);
            assertThat(conflict.at()).isEqualTo(LocalDate.of(2026, 10, 17));
        });
        assertThat(find(once(at(16, 22, 0), at(16, 23, 30))))
                .singleElement()
                .satisfies(conflict -> assertThat(conflict.overlapMinutes()).isEqualTo(30));
        assertThat(find(once(at(16, 22, 0), at(16, 23, 0)))).isEmpty();
        assertThat(find(once(at(17, 1, 0), at(17, 2, 0)))).isEmpty();
    }

    @Test
    void noonIsAnOrdinaryBoundary() {
        mine("오전", at(16, 11, 0), at(16, 12, 0));
        mine("정오 점심", at(16, 12, 0), at(16, 13, 0));

        assertThat(find(once(at(16, 12, 0), at(16, 13, 0))))
                .extracting(ScheduleConflict::title)
                .containsExactly("정오 점심");
        assertThat(find(once(at(16, 11, 59), at(16, 12, 1))))
                .extracting(ScheduleConflict::title, ScheduleConflict::overlapMinutes)
                .containsExactly(tuple("오전", 1L), tuple("정오 점심", 1L));
        assertThat(find(once(at(16, 0, 0), at(16, 1, 0))))
                .as("0시와 12시를 헷갈리지 않는다")
                .isEmpty();
    }

    // --- 반복 ---

    @Test
    void aWeeklyTimeOnChosenWeekdaysOnlyChecksThoseDays() {
        mine("수요일 약속", at(21, 10, 0), at(21, 11, 0));
        mine("목요일 약속", at(22, 10, 30), at(22, 11, 30));
        ConflictTimeSpec tueAndThu = new ConflictTimeSpec(
                at(6, 10, 0), at(6, 11, 0), false, ScheduleRecurrence.WEEKLY, List.of(2, 4), null, "Asia/Seoul");

        assertThat(find(tueAndThu)).singleElement().satisfies(conflict -> {
            assertThat(conflict.title()).isEqualTo("목요일 약속");
            assertThat(conflict.at()).isEqualTo(LocalDate.of(2026, 10, 22));
            assertThat(conflict.overlapMinutes()).isEqualTo(30);
        });
    }

    @Test
    void aSingleTimeHitsTheRightOccurrenceOfAWeeklySchedule() {
        Schedule standup = repeating("월요 회의", at(5, 10, 0), at(5, 11, 0), ScheduleRecurrence.WEEKLY, null);

        assertThat(find(once(at(19, 10, 30), at(19, 12, 0)))).singleElement().satisfies(conflict -> {
            assertThat(conflict.scheduleId()).isEqualTo(standup.id());
            assertThat(conflict.startAt()).isEqualTo(at(19, 10, 0));
            assertThat(conflict.overlapMinutes()).isEqualTo(30);
        });
        assertThat(find(once(at(20, 10, 0), at(20, 11, 0)))).as("회차가 없는 화요일").isEmpty();
    }

    @Test
    void aWeeklyScheduleStartedLongAgoStillCollides() {
        repeating(
                "오래된 주간 회의", at(5, 10, 0).minusWeeks(30), at(5, 11, 0).minusWeeks(30), ScheduleRecurrence.WEEKLY, null);

        assertThat(find(once(at(19, 10, 0), at(19, 11, 0))))
                .singleElement()
                .satisfies(conflict -> assertThat(conflict.startAt()).isEqualTo(at(19, 10, 0)));
    }

    @Test
    void aWeeklyScheduleThatEndedDoesNotCollideAfterItsEnd() {
        repeating("끝난 주간 회의", at(5, 10, 0), at(5, 11, 0), ScheduleRecurrence.WEEKLY, at(12, 23, 59));

        assertThat(find(once(at(12, 10, 0), at(12, 11, 0)))).hasSize(1);
        assertThat(find(once(at(19, 10, 0), at(19, 11, 0)))).isEmpty();
    }

    @Test
    void aWeeklyTimeAgainstAWeeklyScheduleListsTheScheduleOnceAtTheFirstOccurrence() {
        Schedule gym = repeating("주간 헬스", at(6, 19, 0), at(6, 20, 0), ScheduleRecurrence.WEEKLY, null);

        List<ScheduleConflict> found = find(new ConflictTimeSpec(
                at(13, 19, 30), at(13, 21, 0), false, ScheduleRecurrence.WEEKLY, List.of(), null, "Asia/Seoul"));

        assertThat(found).as("겹치는 회차마다 한 줄 — 같은 일정이라도 회차가 다르면 따로다").allSatisfy(conflict -> {
            assertThat(conflict.scheduleId()).isEqualTo(gym.id());
            assertThat(conflict.overlapMinutes()).isEqualTo(30);
            assertThat(conflict.startAt().toLocalTime()).isEqualTo(LocalTime.of(19, 0));
        });
        assertThat(found.getFirst().at()).isEqualTo(LocalDate.of(2026, 10, 13));
        assertThat(found).extracting(ScheduleConflict::at).doesNotHaveDuplicates();
    }

    // --- 빼는 일정 ---

    @Test
    void leavesOutAllDayAndRepeatingTodosAndTheRepeatingScheduleItself() {
        UUID todoCategory = UUID.randomUUID();
        members.categoryTypes.put(todoCategory, "TODO");
        save(Schedule.create(
                ME, input("종일 할 일", at(16, 0, 0), null, true, todoCategory, ScheduleRecurrence.NONE, null, List.of())));
        save(Schedule.create(
                ME,
                input(
                        "매주 할 일",
                        at(9, 11, 0),
                        at(9, 12, 0),
                        false,
                        todoCategory,
                        ScheduleRecurrence.WEEKLY,
                        null,
                        List.of())));
        Schedule itself = repeating("이 일정", at(9, 11, 0), at(9, 16, 0), ScheduleRecurrence.WEEKLY, null);

        assertThat(conflicts
                        .find(ME, once(at(16, 11, 0), at(16, 16, 0)), itself.id(), SEOUL)
                        .conflicts())
                .isEmpty();
        assertThat(find(once(at(16, 11, 0), at(16, 16, 0))))
                .as("자신을 빼지 않으면 걸린다 — 할 일은 그래도 빠진다")
                .extracting(ScheduleConflict::title)
                .containsExactly("이 일정");
    }

    private List<ScheduleConflict> find(ConflictTimeSpec spec) {
        return conflicts.find(ME, spec, null, SEOUL).conflicts();
    }

    private Schedule mine(String title, OffsetDateTime startAt, OffsetDateTime endAt) {
        return mine(title, startAt, endAt, false);
    }

    private Schedule mine(String title, OffsetDateTime startAt, OffsetDateTime endAt, boolean allDay) {
        return save(Schedule.create(
                ME, input(title, startAt, endAt, allDay, null, ScheduleRecurrence.NONE, null, List.of())));
    }

    private Schedule repeating(
            String title,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            ScheduleRecurrence recurrence,
            OffsetDateTime until) {
        return save(Schedule.create(ME, input(title, startAt, endAt, false, null, recurrence, until, List.of())));
    }

    private Schedule save(Schedule schedule) {
        return schedules.save(schedule);
    }

    private static ConflictTimeSpec once(OffsetDateTime startAt, OffsetDateTime endAt) {
        return new ConflictTimeSpec(startAt, endAt, false, ScheduleRecurrence.NONE, List.of(), null, "Asia/Seoul");
    }

    private static NewSchedule input(
            String title,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            boolean allDay,
            UUID categoryId,
            ScheduleRecurrence recurrence,
            OffsetDateTime until,
            List<Integer> weekdays) {
        return new NewSchedule(
                title,
                null,
                startAt,
                endAt,
                allDay,
                "Asia/Seoul",
                null,
                null,
                categoryId,
                List.of(),
                recurrence,
                until,
                null,
                weekdays);
    }

    /** 2026년 10월 그날 그 시각(서울). */
    private static OffsetDateTime at(int day, int hour, int minute) {
        return OffsetDateTime.of(2026, 10, 1, hour, minute, 0, 0, ZoneOffset.ofHours(9))
                .plusDays(day - 1L);
    }
}
