package com.jaeychoi.omnime.domain.schedule.conflict;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleTimeRangeException;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.SchedulesWithJoined;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.MyPlace;
import com.jaeychoi.omnime.domain.schedule.team.Reconfirm;
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamCard;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;
import com.jaeychoi.omnime.domain.schedule.team.list.MyTeamRequest;
import com.jaeychoi.omnime.domain.schedule.team.list.TeamScheduleRow;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleOccurrences;

/** 겹치는 내 일정 — 무엇이 내 일정이고, 무엇이 겹침이며, 반복을 어디까지 보는지. */
class FindScheduleConflictsTest {

    /** 2026-10-05(월) 09:00 서울. */
    private static final Instant NOW = Instant.parse("2026-10-05T00:00:00Z");

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final UUID ME = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();
    private static final UUID TEAM = UUID.randomUUID();

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final InMemoryTeamScheduleRecords records = new InMemoryTeamScheduleRecords();
    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);
    private final List<String> reads = new ArrayList<>();
    private final FindScheduleConflicts conflicts = new FindScheduleConflicts(
            counting(new SchedulesWithJoined(schedules, schedules, members, Set.of("TODO"), records)),
            new ListScheduleOccurrences(schedules, overrides, 92, records),
            members,
            92,
            Clock.fixed(NOW, ZoneOffset.UTC));

    FindScheduleConflictsTest() {
        members.teamRecords = records;
    }

    @Test
    void findsAnOverlappingScheduleWithTheMinutesItOverlaps() {
        Schedule dentist = mine("치과", at(16, 10, 30), at(16, 11, 30));

        ScheduleConflicts found = conflicts.find(ME, once(at(16, 10, 0), at(16, 11, 0)), null, SEOUL);

        assertThat(found.conflicts()).singleElement().satisfies(conflict -> {
            assertThat(conflict.scheduleId()).isEqualTo(dentist.id());
            assertThat(conflict.title()).isEqualTo("치과");
            assertThat(conflict.startAt()).isEqualTo(at(16, 10, 30));
            assertThat(conflict.allDay()).isFalse();
            assertThat(conflict.at()).isEqualTo(LocalDate.of(2026, 10, 16));
            assertThat(conflict.overlapMinutes()).isEqualTo(30);
        });
        assertThat(found.checkedUntil()).isEqualTo(at(16, 11, 0));
        assertThat(found.truncated()).isFalse();
    }

    @Test
    void touchingEdgesAreNotAnOverlap() {
        mine("앞 회의", at(16, 9, 0), at(16, 10, 0));
        mine("뒤 회의", at(16, 11, 0), at(16, 12, 0));

        assertThat(conflicts
                        .find(ME, once(at(16, 10, 0), at(16, 11, 0)), null, SEOUL)
                        .conflicts())
                .isEmpty();
    }

    @Test
    void aMomentInsideTheTimeIsAnOverlapOfZeroMinutes() {
        mine("통화", at(16, 10, 15), at(16, 10, 15));

        assertThat(conflicts
                        .find(ME, once(at(16, 10, 0), at(16, 11, 0)), null, SEOUL)
                        .conflicts())
                .singleElement()
                .satisfies(conflict -> assertThat(conflict.overlapMinutes()).isZero());
    }

    @Test
    void anAllDayScheduleTakesTheWholeDayEvenWithoutAnEnd() {
        Schedule birthday = save(Schedule.create(
                ME, input("엄마 생신", at(16, 0, 0), null, true, null, ScheduleRecurrence.NONE, List.of())));
        mine("다음 날 종일", at(17, 0, 0), at(18, 0, 0), true);

        ScheduleConflicts found = conflicts.find(ME, once(at(16, 19, 0), at(16, 21, 0)), null, SEOUL);

        assertThat(found.conflicts()).singleElement().satisfies(conflict -> {
            assertThat(conflict.scheduleId()).isEqualTo(birthday.id());
            assertThat(conflict.allDay()).isTrue();
            assertThat(conflict.overlapMinutes()).isEqualTo(120);
        });
    }

    @Test
    void anAllDayTimeCollidesWithEverythingThatDay() {
        mine("치과", at(16, 10, 0), at(16, 11, 0));
        mine("전날 밤", at(15, 22, 0), at(16, 0, 0));

        ConflictTimeSpec wholeDay = new ConflictTimeSpec(
                at(16, 0, 0), at(17, 0, 0), true, ScheduleRecurrence.NONE, List.of(), null, "Asia/Seoul");

        assertThat(conflicts.find(ME, wholeDay, null, SEOUL).conflicts())
                .extracting(ScheduleConflict::title)
                .containsExactly("치과");
    }

    @Test
    void leavesOutTodosTheExcludedScheduleAndCancelledOccurrences() {
        UUID todoCategory = UUID.randomUUID();
        members.categoryTypes.put(todoCategory, "TODO");
        save(Schedule.create(
                ME,
                input(
                        "보고서 마감",
                        at(16, 10, 0),
                        at(16, 11, 0),
                        false,
                        todoCategory,
                        ScheduleRecurrence.NONE,
                        List.of())));
        Schedule itself = mine("디자인 리뷰", at(16, 10, 0), at(16, 11, 0));
        Schedule weekly = save(Schedule.create(
                ME, input("주간 회의", at(9, 10, 0), at(9, 11, 0), false, null, ScheduleRecurrence.WEEKLY, List.of())));
        overrides.given(weekly.id(), OccurrenceOverride.cancelled(LocalDate.of(2026, 10, 16)));

        assertThat(conflicts
                        .find(ME, once(at(16, 10, 0), at(16, 11, 0)), itself.id(), SEOUL)
                        .conflicts())
                .isEmpty();
        assertThat(conflicts
                        .find(ME, once(at(23, 10, 0), at(23, 11, 0)), itself.id(), SEOUL)
                        .conflicts())
                .as("지우지 않은 다음 회차는 겹친다")
                .extracting(ScheduleConflict::scheduleId)
                .containsExactly(weekly.id());
    }

    @Test
    void busyIntervalsCarryEachOccurrenceTitleOneLinePerOccurrenceWithoutTodosOrCancelledOccurrences() {
        UUID todoCategory = UUID.randomUUID();
        members.categoryTypes.put(todoCategory, "TODO");
        save(Schedule.create(
                ME,
                input(
                        "보고서 마감",
                        at(14, 18, 0),
                        at(14, 19, 0),
                        false,
                        todoCategory,
                        ScheduleRecurrence.NONE,
                        List.of())));
        Schedule dentist = mine("치과", at(14, 18, 0), at(14, 19, 0));
        Schedule overlapping = mine("저녁 약속", at(14, 18, 30), at(14, 20, 0));
        Schedule daily = save(Schedule.create(
                ME, input("운동", at(13, 7, 0), at(13, 8, 0), false, null, ScheduleRecurrence.DAILY, List.of())));
        overrides.given(daily.id(), OccurrenceOverride.cancelled(LocalDate.of(2026, 10, 14)));
        overrides.given(daily.id(), OccurrenceOverride.of(LocalDate.of(2026, 10, 15), null, null, null, "수영", null));

        List<BusyInterval> busy = conflicts.busyIntervals(ME, at(14, 0, 0), at(16, 0, 0), SEOUL);

        assertThat(busy)
                .as("겹치는 두 일정도 합치지 않고 회차마다 한 줄, 이름은 그 회차의 것, 지운 회차와 할 일은 없다")
                .extracting(BusyInterval::scheduleId, BusyInterval::title, BusyInterval::startAt)
                .containsExactly(
                        tuple(dentist.id(), "치과", at(14, 18, 0)),
                        tuple(overlapping.id(), "저녁 약속", at(14, 18, 30)),
                        tuple(daily.id(), "수영", at(15, 7, 0)));
    }

    @Test
    void countsJoinedSchedulesButNotSkippedOccurrencesOrSchedulesIAmNotIn() {
        Schedule study = save(Schedule.create(
                OTHER, input("주간 스터디", at(6, 20, 0), at(6, 22, 0), false, null, ScheduleRecurrence.WEEKLY, List.of())));
        records.attach(study.id(), OTHER, TEAM, TeamAudience.ALL, true);
        members.join(study.id(), ME, ScheduleRole.EDITOR);
        records.skip(study.id(), ME, LocalDate.of(2026, 10, 13));
        save(Schedule.create(
                OTHER, input("남의 일정", at(13, 20, 0), at(13, 21, 0), false, null, ScheduleRecurrence.NONE, List.of())));

        assertThat(conflicts
                        .find(ME, once(at(13, 20, 0), at(13, 21, 0)), null, SEOUL)
                        .conflicts())
                .as("빠진 회차와 함께하지 않는 일정은 내 일정이 아니다")
                .isEmpty();
        assertThat(conflicts
                        .find(ME, once(at(20, 21, 0), at(20, 23, 0)), null, SEOUL)
                        .conflicts())
                .singleElement()
                .satisfies(conflict -> {
                    assertThat(conflict.scheduleId()).isEqualTo(study.id());
                    assertThat(conflict.startAt()).isEqualTo(at(20, 20, 0));
                    assertThat(conflict.overlapMinutes()).isEqualTo(60);
                });
    }

    @Test
    void aWeeklyTimeFindsTheOccurrenceItCollidesWith() {
        Schedule dinner = mine("저녁 약속", at(20, 19, 0), at(20, 21, 0));
        ConflictTimeSpec everyTuesday = weekly(at(6, 20, 0), at(6, 22, 0), null);

        ScheduleConflicts found = conflicts.find(ME, everyTuesday, null, SEOUL);

        assertThat(found.conflicts()).singleElement().satisfies(conflict -> {
            assertThat(conflict.scheduleId()).isEqualTo(dinner.id());
            assertThat(conflict.at()).isEqualTo(LocalDate.of(2026, 10, 20));
            assertThat(conflict.overlapMinutes()).isEqualTo(60);
        });
        assertThat(found.checkedUntil())
                .as("시작이 지금보다 늦으면 시작부터 92일")
                .isEqualTo(at(6, 20, 0).plusDays(92));
    }

    @Test
    void aWeeklyTimeStopsAtItsEnd() {
        mine("저녁 약속", at(20, 19, 0), at(20, 21, 0));

        ScheduleConflicts found = conflicts.find(ME, weekly(at(6, 20, 0), at(6, 22, 0), at(13, 23, 0)), null, SEOUL);

        assertThat(found.conflicts()).isEmpty();
        assertThat(found.checkedUntil()).as("마지막 회차의 끝까지 봤다").isEqualTo(at(13, 22, 0));
    }

    @Test
    void anEndlessWeeklyTimeStopsAtTheOccurrenceRangeLimit() {
        OffsetDateTime day91 = at(6, 20, 0).plusWeeks(13);
        OffsetDateTime day98 = at(6, 20, 0).plusWeeks(14);
        mine("91일째", day91, day91.plusHours(1));
        mine("98일째", day98, day98.plusHours(1));

        assertThat(conflicts
                        .find(ME, weekly(at(6, 20, 0), at(6, 22, 0), null), null, SEOUL)
                        .conflicts())
                .extracting(ScheduleConflict::title)
                .containsExactly("91일째");
    }

    @Test
    void aSingleTimeFarAheadIsCheckedEvenPastTheLimit() {
        OffsetDateTime far = at(16, 10, 0).plusDays(200);
        mine("먼 일정", far, far.plusHours(1));

        assertThat(conflicts.find(ME, once(far, far.plusHours(2)), null, SEOUL).conflicts())
                .hasSize(1);
    }

    @Test
    void cutsTheListAtFiftyAndSaysSo() {
        save(Schedule.create(
                ME, input("매일 운동", at(5, 20, 0), at(5, 21, 0), false, null, ScheduleRecurrence.DAILY, List.of())));
        ConflictTimeSpec everyDay = new ConflictTimeSpec(
                at(5, 20, 30), at(5, 21, 30), false, ScheduleRecurrence.DAILY, List.of(), null, "Asia/Seoul");

        ScheduleConflicts found = conflicts.find(ME, everyDay, null, SEOUL);

        assertThat(found.conflicts()).hasSize(FindScheduleConflicts.MAX_CONFLICTS);
        assertThat(found.truncated()).isTrue();
        assertThat(found.conflicts()).extracting(ScheduleConflict::at).doesNotHaveDuplicates();
    }

    @Test
    void refusesRecurrenceFieldsThatDoNotFit() {
        assertThatThrownBy(() -> conflicts.find(
                        ME,
                        new ConflictTimeSpec(
                                at(6, 20, 0),
                                at(6, 22, 0),
                                false,
                                ScheduleRecurrence.NONE,
                                List.of(),
                                at(30, 0, 0),
                                "Asia/Seoul"),
                        null,
                        SEOUL))
                .isInstanceOf(InconsistentRecurrenceException.class);
        assertThatThrownBy(() -> conflicts.find(
                        ME,
                        new ConflictTimeSpec(
                                at(6, 20, 0),
                                at(6, 22, 0),
                                false,
                                ScheduleRecurrence.DAILY,
                                List.of(2),
                                null,
                                "Asia/Seoul"),
                        null,
                        SEOUL))
                .isInstanceOf(InconsistentRecurrenceException.class);
        assertThatThrownBy(() -> conflicts.find(ME, once(at(6, 22, 0), at(6, 20, 0)), null, SEOUL))
                .isInstanceOf(InvalidScheduleTimeRangeException.class);
    }

    @Test
    void summarizesOnlyTheRowsIAmDecidingOn() {
        mine("치과", at(16, 10, 30), at(16, 11, 30));
        mine("가족 저녁", at(16, 10, 45), at(16, 12, 0));
        Schedule invited = teamSchedule("디자인 리뷰", at(16, 10, 0), at(16, 11, 0));
        Schedule free = teamSchedule("회식", at(18, 19, 0), at(18, 21, 0));
        Schedule created = teamSchedule("내가 만든 것", at(16, 10, 0), at(16, 11, 0));

        Map<UUID, ConflictSummary> found = conflicts.ofTeamRows(
                ME,
                SEOUL,
                List.of(row(invited, MyPlace.INVITED), row(free, MyPlace.CAN_APPLY), row(created, MyPlace.CREATOR)));

        assertThat(found).containsOnlyKeys(invited.id(), free.id());
        assertThat(found.get(invited.id()).count()).isEqualTo(2);
        assertThat(found.get(invited.id()).first())
                .hasValueSatisfying(first -> assertThat(first.title()).isEqualTo("치과"));
        assertThat(found.get(free.id()).count()).isZero();
        assertThat(found.get(free.id()).first()).isEmpty();
    }

    @Test
    void readsMySchedulesOnceHoweverManyRowsThereAre() {
        mine("치과", at(16, 10, 30), at(16, 11, 30));
        List<TeamScheduleRow> one = List.of(row(teamSchedule("a", at(16, 10, 0), at(16, 11, 0)), MyPlace.INVITED));
        List<TeamScheduleRow> many = new ArrayList<>();
        for (int day = 6; day < 26; day++) {
            many.add(row(teamSchedule("b" + day, at(day, 10, 0), at(day, 11, 0)), MyPlace.INVITED));
        }
        many.add(row(
                teamScheduleRepeating("주간", at(6, 10, 0), at(6, 11, 0), ScheduleRecurrence.WEEKLY), MyPlace.DECLINED));

        conflicts.ofTeamRows(ME, SEOUL, one);
        List<String> forOne = List.copyOf(reads);
        reads.clear();
        Map<UUID, ConflictSummary> forMany = conflicts.ofTeamRows(ME, SEOUL, many);

        assertThat(reads).isEqualTo(forOne).containsExactly("findOverlapping", "findCountingDaysStartedBefore");
        assertThat(forMany.values())
                .extracting(ConflictSummary::count)
                .contains(1)
                .hasSize(21);
    }

    @Test
    void aReconfirmationLooksAtTheChangedTimeAndLeavesTheScheduleItselfOut() {
        Schedule meeting = teamScheduleRepeating("프로젝트 회의", at(6, 15, 0), at(6, 17, 0), ScheduleRecurrence.WEEKLY);
        members.join(meeting.id(), ME, ScheduleRole.EDITOR);
        mine("헬스", at(13, 16, 30), at(13, 18, 0));
        mine("다른 주 헬스", at(20, 16, 30), at(20, 18, 0));
        TeamScheduleRequest series =
                TeamScheduleRequest.pending(meeting.id(), ME, TeamRequestKind.RECONFIRM, null, NOW);
        TeamScheduleRequest oneWeek = TeamScheduleRequest.pending(
                meeting.id(), ME, TeamRequestKind.RECONFIRM, LocalDate.of(2026, 10, 13), NOW);

        Map<UUID, ConflictSummary> found =
                conflicts.ofTeamRequests(ME, SEOUL, List.of(request(series, meeting), request(oneWeek, meeting)));

        assertThat(found.get(series.id()).count()).isEqualTo(2);
        assertThat(found.get(oneWeek.id()).count()).isEqualTo(1);
        assertThat(found.get(oneWeek.id()).first())
                .hasValueSatisfying(first -> assertThat(first.title()).isEqualTo("헬스"));
    }

    private Schedule mine(String title, OffsetDateTime startAt, OffsetDateTime endAt) {
        return mine(title, startAt, endAt, false);
    }

    private Schedule mine(String title, OffsetDateTime startAt, OffsetDateTime endAt, boolean allDay) {
        return save(
                Schedule.create(ME, input(title, startAt, endAt, allDay, null, ScheduleRecurrence.NONE, List.of())));
    }

    private Schedule teamSchedule(String title, OffsetDateTime startAt, OffsetDateTime endAt) {
        return teamScheduleRepeating(title, startAt, endAt, ScheduleRecurrence.NONE);
    }

    private Schedule teamScheduleRepeating(
            String title, OffsetDateTime startAt, OffsetDateTime endAt, ScheduleRecurrence recurrence) {
        Schedule schedule =
                save(Schedule.create(OTHER, input(title, startAt, endAt, false, null, recurrence, List.of())));
        records.attach(schedule.id(), OTHER, TEAM, TeamAudience.ALL, true);
        return schedule;
    }

    private Schedule save(Schedule schedule) {
        return schedules.save(schedule);
    }

    private static TeamScheduleRow row(Schedule schedule, MyPlace place) {
        return new TeamScheduleRow(
                schedule,
                place,
                TeamCategoryType.PLAIN,
                1,
                null,
                new Reconfirm(false, List.of()),
                "민지",
                false,
                false,
                false,
                List.of());
    }

    private static MyTeamRequest request(TeamScheduleRequest request, Schedule schedule) {
        return new MyTeamRequest(request, schedule, new TeamCard(TEAM, "팀", null), TeamCategoryType.PLAIN, "민지", false);
    }

    private static ConflictTimeSpec once(OffsetDateTime startAt, OffsetDateTime endAt) {
        return new ConflictTimeSpec(startAt, endAt, false, ScheduleRecurrence.NONE, List.of(), null, "Asia/Seoul");
    }

    private static ConflictTimeSpec weekly(OffsetDateTime startAt, OffsetDateTime endAt, OffsetDateTime until) {
        return new ConflictTimeSpec(startAt, endAt, false, ScheduleRecurrence.WEEKLY, List.of(), until, "Asia/Seoul");
    }

    private static NewSchedule input(
            String title,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            boolean allDay,
            UUID categoryId,
            ScheduleRecurrence recurrence,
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
                null,
                null,
                weekdays);
    }

    /** 2026년 10월 그날 그 시각(서울). */
    private static OffsetDateTime at(int day, int hour, int minute) {
        return OffsetDateTime.of(2026, 10, 1, hour, minute, 0, 0, ZoneOffset.ofHours(9))
                .plusDays(day - 1L);
    }

    /** 일정 저장소에 무엇을 몇 번 물었는지 적는다 — 줄 수만큼 묻지 않는지 본다. */
    private ScheduleRepository counting(ScheduleRepository delegate) {
        return (ScheduleRepository) Proxy.newProxyInstance(
                ScheduleRepository.class.getClassLoader(),
                new Class<?>[] {ScheduleRepository.class},
                (proxy, method, args) -> {
                    reads.add(method.getName());
                    try {
                        return method.invoke(delegate, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
    }
}
