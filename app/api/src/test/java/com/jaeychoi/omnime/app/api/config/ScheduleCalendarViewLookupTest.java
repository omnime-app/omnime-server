package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.InMemoryScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.interpretation.view.AnswerCalendarView;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarEntry;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarViewAnswer;
import com.jaeychoi.omnime.domain.interpretation.view.ViewConditions;
import com.jaeychoi.omnime.domain.interpretation.view.ViewItem;
import com.jaeychoi.omnime.domain.interpretation.view.ViewKind;
import com.jaeychoi.omnime.domain.interpretation.view.ViewStatus;
import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;
import com.jaeychoi.omnime.domain.schedule.port.InMemoryScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.SchedulesWithJoined;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleOccurrences;

/**
 * 대화의 보기가 보는 달력이 앱의 달력 회차 목록과 같은지 — 함께하는 일정(보기만 하는 자리도), 반복을 회차로 펼치기와 회차 예외(지운
 * 회차·옮긴 회차·이 회차만 바꾼 이름), 보는 사람의 성격(내 종류·소유자 종류), 체크. 그리고 남긴 줄을 <b>지금 모습으로</b> 그리는지.
 */
class ScheduleCalendarViewLookupTest {

    private static final UUID ME = UUID.randomUUID();
    private static final UUID FRIEND = UUID.randomUUID();
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    /** 2026-10-05(월). */
    private static final LocalDate MONDAY = LocalDate.of(2026, 10, 5);

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);
    private final InMemoryScheduleCategoryRepository categories = new InMemoryScheduleCategoryRepository();
    private final InMemoryScheduleCompletions completions = new InMemoryScheduleCompletions();
    private final ScheduleCalendarViewLookup calendar = new ScheduleCalendarViewLookup(
            new ListScheduleOccurrences(
                    new SchedulesWithJoined(schedules, schedules, members, TodoCategoryIds.typeNames()),
                    overrides,
                    ScheduleCalendarViewLookup.MAX_RANGE_DAYS),
            schedules,
            members,
            schedules,
            overrides,
            categories,
            completions,
            userId -> SEOUL);

    private final ScheduleCategory myTodo =
            categories.save(ScheduleCategory.createUserCategory(ME, "할 일", "#112233", CategoryType.TODO, 0));
    private final ScheduleCategory friendsTrip =
            categories.save(ScheduleCategory.createUserCategory(FRIEND, "여행", "#112233", CategoryType.ITINERARY, 0));

    /** 매주 월요일 회의는 한 주 동안 한 줄, 기간 안의 회차마다 한 줄이다. 지운 회차는 없고 옮긴 회차는 옮긴 시각이다. */
    @Test
    void expandsRecurringSchedulesIntoOccurrencesFollowingTheirExceptions() {
        Schedule weekly = save(ME, "주간 회의", MONDAY.atTime(10, 0), null, ScheduleRecurrence.WEEKLY);
        overrides.given(weekly.id(), OccurrenceOverride.cancelled(MONDAY.plusWeeks(1)));
        overrides.given(
                weekly.id(),
                OccurrenceOverride.of(
                        MONDAY.plusWeeks(2),
                        at(MONDAY.plusWeeks(2).plusDays(1).atTime(15, 0)),
                        at(MONDAY.plusWeeks(2).plusDays(1).atTime(16, 0)),
                        false,
                        "회의(화)",
                        null));

        List<CalendarEntry> found = calendar.within(ME, dayStart(MONDAY), dayStart(MONDAY.plusWeeks(3)));

        assertThat(found).extracting(CalendarEntry::occurrenceDate).containsExactly(MONDAY, MONDAY.plusWeeks(2));
        assertThat(found.get(1).startAt())
                .isEqualTo(at(MONDAY.plusWeeks(2).plusDays(1).atTime(15, 0)));
        assertThat(found.get(1).title()).isEqualTo("회의(화)");
        assertThat(found).allSatisfy(entry -> assertThat(entry.recurring()).isTrue());
    }

    /** 함께하는 일정은 자리를 가리지 않고 든다 — 보기만 하는 사람도 본다. 성격은 소유자 종류의 것이다. */
    @Test
    void includesSharedSchedulesWithTheOwnersKind() {
        Schedule trip = save(FRIEND, "강릉", MONDAY.atTime(9, 0), friendsTrip.id(), ScheduleRecurrence.NONE);
        members.join(trip.id(), ME, ScheduleRole.VIEWER);
        members.categoryTypes.put(friendsTrip.id(), CategoryType.ITINERARY.name());
        Schedule report = save(ME, "보고서", MONDAY.atTime(11, 0), myTodo.id(), ScheduleRecurrence.NONE);
        save(ME, "점심", MONDAY.atTime(12, 0), null, ScheduleRecurrence.NONE);

        List<CalendarEntry> found = calendar.within(ME, dayStart(MONDAY), dayStart(MONDAY.plusDays(1)));

        assertThat(found).extracting(CalendarEntry::title).containsExactly("강릉", "보고서", "점심");
        assertThat(found).extracting(CalendarEntry::kind).containsExactly(ViewKind.ITINERARY, ViewKind.TODO, null);
        assertThat(found.get(0).scheduleId()).isEqualTo(trip.id());
        assertThat(found.get(1).scheduleId()).isEqualTo(report.id());
        assertThat(found).extracting(CalendarEntry::occurrenceDate).containsOnlyNulls();
    }

    /** 체크는 달력과 같은 완료 기록이다. 반복 할 일은 회차마다, 한 번짜리 할 일은 기록이 있는지로. */
    @Test
    void readsTheSameCompletionsAsTheCalendar() {
        Schedule daily = save(ME, "단어 외우기", MONDAY.atTime(7, 0), myTodo.id(), ScheduleRecurrence.DAILY);
        Schedule report = save(ME, "보고서", MONDAY.atTime(11, 0), myTodo.id(), ScheduleRecurrence.NONE);
        completions.complete(daily.id(), MONDAY, java.time.Instant.now());
        completions.complete(report.id(), MONDAY, java.time.Instant.now());

        List<CalendarEntry> found = calendar.within(ME, dayStart(MONDAY), dayStart(MONDAY.plusDays(2)));

        assertThat(found)
                .extracting(CalendarEntry::title, CalendarEntry::completed)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("단어 외우기", true),
                        org.assertj.core.groups.Tuple.tuple("보고서", true),
                        org.assertj.core.groups.Tuple.tuple("단어 외우기", false));
    }

    /** 조건으로 찾기까지 — 이번 주 남은 할 일은 해낸 회차를 빼고, 체크가 없는 일정도 뺀다. */
    @Test
    void answersRemainingTodosOfTheWeek() {
        Schedule daily = save(ME, "단어 외우기", MONDAY.atTime(7, 0), myTodo.id(), ScheduleRecurrence.DAILY);
        save(ME, "점심", MONDAY.atTime(12, 0), null, ScheduleRecurrence.NONE);
        completions.complete(daily.id(), MONDAY, java.time.Instant.now());

        CalendarViewAnswer answer = new AnswerCalendarView(calendar)
                .answer(
                        ME,
                        new ViewConditions(
                                MONDAY, MONDAY.plusWeeks(1), List.of(ViewKind.TODO), null, ViewStatus.OPEN, false),
                        MONDAY.atTime(9, 0).atZone(SEOUL));

        assertThat(answer.total()).isEqualTo(6);
        assertThat(answer.items())
                .extracting(ViewItem::occurrenceDate)
                .containsExactly(
                        MONDAY.plusDays(1),
                        MONDAY.plusDays(2),
                        MONDAY.plusDays(3),
                        MONDAY.plusDays(4),
                        MONDAY.plusDays(5));
    }

    /**
     * 남긴 줄은 지금 모습으로 그린다 — 이름을 바꿨으면 바꾼 이름, 옮긴 회차는 옮긴 시각. 지운 일정, 지운 회차, 함께하기에서 빠진 일정의
     * 줄은 없다.
     */
    @Test
    void drawsItemsAsTheyAreNow() {
        Schedule dentist = save(ME, "치과", MONDAY.atTime(10, 0), null, ScheduleRecurrence.NONE);
        Schedule weekly = save(ME, "주간 회의", MONDAY.atTime(10, 0), null, ScheduleRecurrence.WEEKLY);
        Schedule gone = save(ME, "지울 일정", MONDAY.atTime(13, 0), null, ScheduleRecurrence.NONE);
        Schedule shared = save(FRIEND, "함께", MONDAY.atTime(14, 0), null, ScheduleRecurrence.NONE);
        members.join(shared.id(), ME, ScheduleRole.VIEWER);
        Schedule left = save(FRIEND, "빠진 일정", MONDAY.atTime(15, 0), null, ScheduleRecurrence.NONE);
        members.join(left.id(), ME, ScheduleRole.EDITOR);
        ViewItem dentistItem = new ViewItem(dentist.id(), null);
        ViewItem moved = new ViewItem(weekly.id(), MONDAY);
        ViewItem cancelled = new ViewItem(weekly.id(), MONDAY.plusWeeks(1));
        ViewItem goneItem = new ViewItem(gone.id(), null);
        ViewItem sharedItem = new ViewItem(shared.id(), null);
        ViewItem leftItem = new ViewItem(left.id(), null);

        schedules.update(
                dentist.id(),
                ME,
                schedule -> schedule.applying(new ScheduleUpdate(
                        "치과 정기검진", null, null, null, null, null, null, null, null, false, null, null, null, false)));
        overrides.given(
                weekly.id(),
                OccurrenceOverride.of(MONDAY, at(MONDAY.atTime(17, 0)), at(MONDAY.atTime(18, 0)), false, null, null));
        overrides.given(weekly.id(), OccurrenceOverride.cancelled(MONDAY.plusWeeks(1)));
        schedules.deleteById(gone.id());
        members.remove(left.id(), ME);

        Map<ViewItem, CalendarEntry> now =
                calendar.current(ME, List.of(dentistItem, moved, cancelled, goneItem, sharedItem, leftItem));

        assertThat(now).containsOnlyKeys(dentistItem, moved, sharedItem);
        assertThat(now.get(dentistItem).title()).isEqualTo("치과 정기검진");
        assertThat(now.get(moved).startAt()).isEqualTo(at(MONDAY.atTime(17, 0)));
        assertThat(now.get(moved).occurrenceDate()).isEqualTo(MONDAY);
        assertThat(now.get(sharedItem).title()).isEqualTo("함께");
    }

    private Schedule save(
            UUID owner, String title, java.time.LocalDateTime start, UUID categoryId, ScheduleRecurrence recurrence) {
        OffsetDateTime startAt = at(start);
        return schedules.save(Schedule.create(
                owner,
                new NewSchedule(
                        title,
                        null,
                        startAt,
                        startAt.plusHours(1),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        categoryId,
                        List.of(),
                        recurrence,
                        null,
                        ExternalCalendarLink.none())));
    }

    private static OffsetDateTime at(java.time.LocalDateTime local) {
        return local.atZone(SEOUL).toOffsetDateTime();
    }

    private static OffsetDateTime dayStart(LocalDate day) {
        return day.atStartOfDay(SEOUL).toOffsetDateTime();
    }
}
