package com.jaeychoi.omnime.domain.schedule.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleCursorException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleLimitException;
import com.jaeychoi.omnime.domain.schedule.model.CursorPage;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.SchedulePeriod;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSearchCriteria;

class SearchSchedulesTest {

    private static final Instant NOW = Instant.parse("2026-08-29T00:00:00Z");
    private static final OffsetDateTime PAST = OffsetDateTime.parse("2026-08-01T09:00:00Z");
    private static final OffsetDateTime FUTURE = OffsetDateTime.parse("2026-09-01T09:00:00Z");

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final SearchSchedules searchSchedules = new SearchSchedules(schedules, Clock.fixed(NOW, ZoneOffset.UTC));

    private final UUID userId = UUID.randomUUID();

    @Test
    void textMatchesTitleLocationAndDescription() {
        Schedule byTitle = save(schedule("치과 예약", null, null, FUTURE));
        Schedule byLocation = save(schedule("정기 검진", null, "연세치과", FUTURE));
        Schedule byDescription = save(schedule("외출", "치과 다녀오기", null, FUTURE));
        save(schedule("팀 회의", "분기 계획", "회의실 A", FUTURE));

        List<UUID> found = idsOf(search("치과", null, SchedulePeriod.ALL));

        assertThat(found).containsExactlyInAnyOrder(byTitle.id(), byLocation.id(), byDescription.id());
    }

    @Test
    void textMatchIgnoresCase() {
        Schedule standup = save(schedule("Daily Standup", null, null, FUTURE));

        assertThat(idsOf(search("standup", null, SchedulePeriod.ALL))).containsExactly(standup.id());
        assertThat(idsOf(search("DAILY", null, SchedulePeriod.ALL))).containsExactly(standup.id());
        assertThat(idsOf(search("dAiLy StAnDuP", null, SchedulePeriod.ALL))).containsExactly(standup.id());
    }

    /** {@code %}는 와일드카드가 아니라 그 문자 자체다. 와일드카드로 새면 아무 일정이나 다 걸린다. */
    @Test
    void wildcardCharactersInQueryTextAreMatchedLiterally() {
        Schedule discount = save(schedule("할인 20% 쿠폰 만료", null, null, FUTURE));
        save(schedule("팀 회의", null, null, FUTURE));

        assertThat(idsOf(search("20%", null, SchedulePeriod.ALL))).containsExactly(discount.id());
        assertThat(idsOf(search("%", null, SchedulePeriod.ALL))).containsExactly(discount.id());
        assertThat(idsOf(search("_", null, SchedulePeriod.ALL))).isEmpty();
    }

    @Test
    void blankTextIsNoTextFilter() {
        Schedule meeting = save(schedule("팀 회의", null, null, FUTURE));

        assertThat(idsOf(search("   ", null, SchedulePeriod.ALL))).containsExactly(meeting.id());
        assertThat(idsOf(search(null, null, SchedulePeriod.ALL))).containsExactly(meeting.id());
    }

    @Test
    void categoryFilterKeepsOnlyThatCategory() {
        UUID workId = UUID.randomUUID();
        Schedule work = save(schedule("팀 회의", null, null, FUTURE, workId, ScheduleRecurrence.NONE, null));
        save(schedule("치과", null, null, FUTURE, UUID.randomUUID(), ScheduleRecurrence.NONE, null));
        save(schedule("무카테고리", null, null, FUTURE));

        assertThat(idsOf(search(null, workId, SchedulePeriod.ALL))).containsExactly(work.id());
    }

    @Test
    void upcomingAndPastSplitEverySchedule() {
        Schedule past = save(schedule("지난 회의", null, null, PAST));
        Schedule future = save(schedule("다음 회의", null, null, FUTURE));

        assertThat(idsOf(search(null, null, SchedulePeriod.UPCOMING))).containsExactly(future.id());
        assertThat(idsOf(search(null, null, SchedulePeriod.PAST))).containsExactly(past.id());
        assertThat(idsOf(search(null, null, SchedulePeriod.ALL))).containsExactlyInAnyOrder(past.id(), future.id());
    }

    /** 지금 진행 중인 일정은 시작이 과거여도 아직 끝나지 않았으므로 UPCOMING이다. */
    @Test
    void ongoingScheduleIsUpcoming() {
        OffsetDateTime now = NOW.atOffset(ZoneOffset.UTC);
        Schedule ongoing = save(schedule("진행 중", null, null, now.minusHours(1), now.plusHours(1)));

        assertThat(idsOf(search(null, null, SchedulePeriod.UPCOMING))).containsExactly(ongoing.id());
        assertThat(idsOf(search(null, null, SchedulePeriod.PAST))).isEmpty();
    }

    /**
     * 매주 도는 계열은 저장된 {@code startAt}이 첫 회차의 시각이라 그것만 보면 과거다. 계열이 아직
     * 끝나지 않았으면 UPCOMING이어야 한다 — 그렇지 않으면 사용자가 매주 나가는 스탠드업을 "다가오는
     * 일정"에서 찾을 수 없다.
     */
    @Test
    void runningRecurringSeriesIsUpcomingEvenThoughItStartedInThePast() {
        Schedule endless = save(
                newSchedule("주간 스탠드업", null, null, PAST, PAST.plusMinutes(30), null, ScheduleRecurrence.WEEKLY, null));
        Schedule finished = save(newSchedule(
                "끝난 스터디", null, null, PAST, PAST.plusHours(1), null, ScheduleRecurrence.WEEKLY, PAST.plusDays(7)));

        assertThat(idsOf(search(null, null, SchedulePeriod.UPCOMING))).containsExactly(endless.id());
        assertThat(idsOf(search(null, null, SchedulePeriod.PAST))).containsExactly(finished.id());
    }

    @Test
    void allThreeFiltersCombineWithAnd() {
        UUID healthId = UUID.randomUUID();
        Schedule wanted = save(schedule("치과 정기 검진", null, null, FUTURE, healthId, ScheduleRecurrence.NONE, null));
        save(schedule("치과 정기 검진", null, null, PAST, healthId, ScheduleRecurrence.NONE, null));
        save(schedule("치과 정기 검진", null, null, FUTURE, UUID.randomUUID(), ScheduleRecurrence.NONE, null));
        save(schedule("팀 회의", null, null, FUTURE, healthId, ScheduleRecurrence.NONE, null));

        assertThat(idsOf(search("치과", healthId, SchedulePeriod.UPCOMING))).containsExactly(wanted.id());
    }

    @Test
    void otherUsersSchedulesNeverAppear() {
        UUID otherUserId = UUID.randomUUID();
        Schedule mine = save(schedule("치과 예약", null, null, FUTURE));
        schedules.save(Schedule.create(otherUserId, schedule("치과 예약", null, null, FUTURE)));

        assertThat(idsOf(search("치과", null, SchedulePeriod.ALL))).containsExactly(mine.id());
        assertThat(idsOf(search(null, null, SchedulePeriod.ALL))).containsExactly(mine.id());
    }

    /** UPCOMING은 가장 가까운 일정부터, 과거를 포함하는 검색은 가장 최근 일정부터 읽는다. */
    @Test
    void upcomingReadsForwardAndTheRestReadBackward() {
        Schedule oldest = save(schedule("회의", null, null, PAST.minusDays(10)));
        Schedule older = save(schedule("회의", null, null, PAST));
        Schedule soon = save(schedule("회의", null, null, FUTURE));
        Schedule later = save(schedule("회의", null, null, FUTURE.plusDays(10)));

        assertThat(idsOf(search("회의", null, SchedulePeriod.UPCOMING))).containsExactly(soon.id(), later.id());
        assertThat(idsOf(search("회의", null, SchedulePeriod.PAST))).containsExactly(older.id(), oldest.id());
        assertThat(idsOf(search("회의", null, SchedulePeriod.ALL)))
                .containsExactly(later.id(), soon.id(), older.id(), oldest.id());
    }

    /**
     * 커서 경계에서 항목이 중복되거나 누락되지 않아야 한다. 같은 시각에 시작하는 일정을 섞어 id
     * 타이브레이커까지 함께 고정한다.
     */
    @Test
    void pagingAcrossCursorBoundaryHasNoDuplicatesOrGaps() {
        List<UUID> expected = new ArrayList<>();
        for (int day = 1; day <= 3; day++) {
            OffsetDateTime startAt = FUTURE.plusDays(day);
            save(schedule("검색 대상", null, null, startAt));
            save(schedule("검색 대상", null, null, startAt));
        }
        save(schedule("걸리지 않는 일정", null, null, FUTURE));
        idsOf(search("검색 대상", null, SchedulePeriod.UPCOMING)).forEach(expected::add);

        List<UUID> collected = new ArrayList<>();
        String cursor = null;
        boolean hasNext = true;
        while (hasNext) {
            CursorPage<Schedule> page =
                    searchSchedules.search(userId, criteria("검색 대상", null, SchedulePeriod.UPCOMING), cursor, 2);
            page.content().forEach(schedule -> collected.add(schedule.id()));
            cursor = page.nextCursor();
            hasNext = page.hasNext();
        }

        assertThat(expected).hasSize(6);
        assertThat(collected).containsExactlyElementsOf(expected);
    }

    /** 내림차순 페이징도 같은 계약을 지켜야 한다. 정렬만 뒤집고 커서 비교를 그대로 두면 여기서 깨진다. */
    @Test
    void descendingPagingAcrossCursorBoundaryHasNoDuplicatesOrGaps() {
        for (int day = 1; day <= 5; day++) {
            save(schedule("회의", null, null, PAST.minusDays(day)));
        }
        List<UUID> expected = idsOf(search("회의", null, SchedulePeriod.ALL));

        List<UUID> collected = new ArrayList<>();
        String cursor = null;
        boolean hasNext = true;
        while (hasNext) {
            CursorPage<Schedule> page =
                    searchSchedules.search(userId, criteria("회의", null, SchedulePeriod.ALL), cursor, 2);
            page.content().forEach(schedule -> collected.add(schedule.id()));
            cursor = page.nextCursor();
            hasNext = page.hasNext();
        }

        assertThat(collected).containsExactlyElementsOf(expected);
    }

    /** 조건이 하나도 없는 검색은 거절하지 않는다. 사용자의 일정 전체를 페이지로 돌려준다. */
    @Test
    void searchWithoutAnyFilterReturnsEverythingPaged() {
        for (int day = 1; day <= 3; day++) {
            save(schedule("일정 " + day, null, null, FUTURE.plusDays(day)));
        }

        CursorPage<Schedule> page = searchSchedules.search(userId, criteria(null, null, SchedulePeriod.ALL), null, 2);

        assertThat(page.content()).hasSize(2);
        assertThat(page.hasNext()).isTrue();
        assertThat(page.nextCursor()).isNotNull();
    }

    /** 헤더가 "37개 찾았어요"를 그리려면 지금 실어 보낸 개수가 아니라 전체 개수여야 한다. */
    @Test
    void theFirstPageCarriesTheTotalCountOfEveryMatchRegardlessOfLimit() {
        for (int day = 1; day <= 7; day++) {
            save(schedule("검색 대상", null, null, FUTURE.plusDays(day)));
        }
        save(schedule("걸리지 않는 일정", null, null, FUTURE));

        CursorPage<Schedule> firstPage =
                searchSchedules.search(userId, criteria("검색 대상", null, SchedulePeriod.UPCOMING), null, 2);

        assertThat(firstPage.content()).hasSize(2);
        assertThat(firstPage.totalElements()).contains(7L);
    }

    /** 개수는 페이징을 끝까지 걸었을 때 나오는 행 수와 같아야 한다. */
    @Test
    void theTotalMatchesTheNumberOfRowsAFullPagingWalkReturns() {
        for (int day = 1; day <= 5; day++) {
            save(schedule("회의", null, null, FUTURE.plusDays(day)));
            save(schedule("회의", null, null, PAST.minusDays(day)));
        }

        CursorPage<Schedule> firstPage =
                searchSchedules.search(userId, criteria("회의", null, SchedulePeriod.ALL), null, 3);

        List<UUID> walked = new ArrayList<>();
        CursorPage<Schedule> page = firstPage;
        while (true) {
            page.content().forEach(schedule -> walked.add(schedule.id()));
            if (!page.hasNext()) {
                break;
            }
            page = searchSchedules.search(userId, criteria("회의", null, SchedulePeriod.ALL), page.nextCursor(), 3);
        }

        assertThat(firstPage.totalElements()).contains((long) walked.size());
        assertThat(walked).hasSize(10);
    }

    /** 두 번째 페이지부터는 세지 않는다. 클라이언트가 첫 응답의 값을 들고 간다. */
    @Test
    void laterPagesCarryNoTotal() {
        for (int day = 1; day <= 4; day++) {
            save(schedule("회의", null, null, FUTURE.plusDays(day)));
        }

        CursorPage<Schedule> firstPage =
                searchSchedules.search(userId, criteria("회의", null, SchedulePeriod.UPCOMING), null, 2);
        CursorPage<Schedule> secondPage = searchSchedules.search(
                userId, criteria("회의", null, SchedulePeriod.UPCOMING), firstPage.nextCursor(), 2);

        assertThat(firstPage.totalElements()).contains(4L);
        assertThat(secondPage.content()).isNotEmpty();
        assertThat(secondPage.totalElements()).isEmpty();
    }

    @Test
    void theTotalRespectsEveryFilterAndTheirCombination() {
        UUID healthId = UUID.randomUUID();
        save(schedule("치과 검진", null, null, FUTURE, healthId, ScheduleRecurrence.NONE, null));
        save(schedule("치과 검진", null, null, FUTURE.plusDays(1), healthId, ScheduleRecurrence.NONE, null));
        save(schedule("치과 검진", null, null, PAST, healthId, ScheduleRecurrence.NONE, null));
        save(schedule("치과 검진", null, null, FUTURE, UUID.randomUUID(), ScheduleRecurrence.NONE, null));
        save(schedule("팀 회의", null, null, FUTURE, healthId, ScheduleRecurrence.NONE, null));

        assertThat(search(null, null, SchedulePeriod.ALL).totalElements()).contains(5L);
        assertThat(search("치과", null, SchedulePeriod.ALL).totalElements()).contains(4L);
        assertThat(search(null, healthId, SchedulePeriod.ALL).totalElements()).contains(4L);
        assertThat(search(null, null, SchedulePeriod.UPCOMING).totalElements()).contains(4L);
        assertThat(search("치과", healthId, SchedulePeriod.UPCOMING).totalElements())
                .contains(2L);
    }

    /** 다른 사용자의 일정은 목록에서만이 아니라 개수에서도 빠져야 한다. */
    @Test
    void theTotalNeverCountsAnotherUsersSchedules() {
        save(schedule("치과 예약", null, null, FUTURE));
        UUID otherUserId = UUID.randomUUID();
        schedules.save(Schedule.create(otherUserId, schedule("치과 예약", null, null, FUTURE)));
        schedules.save(Schedule.create(otherUserId, schedule("치과 예약", null, null, PAST)));

        assertThat(search("치과", null, SchedulePeriod.ALL).totalElements()).contains(1L);
    }

    @Test
    void limitOutsideTheAllowedRangeIsRejected() {
        assertThrows(
                InvalidScheduleLimitException.class,
                () -> searchSchedules.search(userId, criteria(null, null, SchedulePeriod.ALL), null, 0));
        assertThrows(
                InvalidScheduleLimitException.class,
                () -> searchSchedules.search(
                        userId, criteria(null, null, SchedulePeriod.ALL), null, ListSchedules.MAX_LIMIT + 1));
    }

    @Test
    void invalidCursorIsRejected() {
        assertThrows(
                InvalidScheduleCursorException.class,
                () -> searchSchedules.search(
                        userId, criteria(null, null, SchedulePeriod.ALL), "not-a-valid-cursor!!", 20));
    }

    private List<UUID> idsOf(CursorPage<Schedule> page) {
        return page.content().stream().map(Schedule::id).toList();
    }

    private CursorPage<Schedule> search(String text, UUID categoryId, SchedulePeriod period) {
        return searchSchedules.search(userId, criteria(text, categoryId, period), null, 20);
    }

    private static ScheduleSearchCriteria criteria(String text, UUID categoryId, SchedulePeriod period) {
        return new ScheduleSearchCriteria(text, categoryId, period);
    }

    private Schedule save(NewSchedule input) {
        return schedules.save(Schedule.create(userId, input));
    }

    private static NewSchedule schedule(String title, String description, String location, OffsetDateTime startAt) {
        return newSchedule(title, description, location, startAt, startAt.plusHours(1), null, null, null);
    }

    private static NewSchedule schedule(
            String title, String description, String location, OffsetDateTime startAt, OffsetDateTime endAt) {
        return newSchedule(title, description, location, startAt, endAt, null, null, null);
    }

    private static NewSchedule schedule(
            String title,
            String description,
            String location,
            OffsetDateTime startAt,
            UUID categoryId,
            ScheduleRecurrence recurrence,
            OffsetDateTime recurrenceEndAt) {
        return newSchedule(
                title, description, location, startAt, startAt.plusHours(1), categoryId, recurrence, recurrenceEndAt);
    }

    private static NewSchedule newSchedule(
            String title,
            String description,
            String location,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            UUID categoryId,
            ScheduleRecurrence recurrence,
            OffsetDateTime recurrenceEndAt) {
        return new NewSchedule(
                title,
                description,
                startAt,
                endAt,
                false,
                "UTC",
                location,
                null,
                categoryId,
                List.of(),
                recurrence,
                recurrenceEndAt);
    }
}
