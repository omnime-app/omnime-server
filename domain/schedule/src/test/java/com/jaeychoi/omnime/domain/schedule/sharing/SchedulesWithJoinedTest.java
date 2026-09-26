package com.jaeychoi.omnime.domain.schedule.sharing;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.OverdueSchedules;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.SchedulePeriod;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSearchCriteria;
import com.jaeychoi.omnime.domain.schedule.sharing.link.InMemoryShareLinks;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.ListOverdueSchedules;
import com.jaeychoi.omnime.domain.schedule.usecase.ListSchedules;
import com.jaeychoi.omnime.domain.schedule.usecase.ListSchedulesInRange;
import com.jaeychoi.omnime.domain.schedule.usecase.SearchSchedules;
import com.jaeychoi.omnime.support.common.CursorPage;

/**
 * 목록에 함께하는 일정이 더해지는 규칙. 누가 무엇을 보는지, 보는 사람의 카테고리로 거르는지, 두 쪽을 합친 페이지가 빠지거나
 * 겹치지 않는지를 고정한다.
 */
class SchedulesWithJoinedTest {

    private static final Instant NOW = Instant.parse("2026-09-26T03:00:00Z");
    private static final OffsetDateTime MONDAY = OffsetDateTime.parse("2026-09-28T00:00:00Z");
    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID MEMBER = UUID.randomUUID();
    private static final UUID STRANGER = UUID.randomUUID();
    private static final UUID OWNER_CATEGORY = UUID.randomUUID();
    private static final UUID MEMBER_TODO = UUID.randomUUID();

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final SchedulesWithJoined visible = new SchedulesWithJoined(schedules, schedules, members);
    private final ViewSchedule view = new ViewSchedule(
            new ResolveScheduleAccess(members), schedules, members, new InMemoryShareLinks(schedules, members), clock);

    private final Schedule shared = schedules.save(Schedule.create(OWNER, at("함께 회의", MONDAY.plusHours(6))));

    {
        members.join(shared.id(), MEMBER, ScheduleRole.VIEWER);
    }

    @Test
    void showsTheSharedScheduleInTheCalendarOfEveryoneInItAndNoOneElse() {
        Schedule mine = schedules.save(Schedule.create(MEMBER, at("내 일정", MONDAY.plusHours(9))));
        ListSchedulesInRange range = new ListSchedulesInRange(visible);

        assertThat(range.list(MEMBER, MONDAY, MONDAY.plusDays(1)))
                .extracting(Schedule::id)
                .containsExactly(shared.id(), mine.id());
        assertThat(range.list(OWNER, MONDAY, MONDAY.plusDays(1)))
                .extracting(Schedule::id)
                .containsExactly(shared.id());
        assertThat(range.list(STRANGER, MONDAY, MONDAY.plusDays(1))).isEmpty();
    }

    /** 목록에서도 상세와 같이 보는 사람의 카테고리·알림이고, 소유자 기기의 캘린더 짝은 비운다. */
    @Test
    void listsTheSharedScheduleWithTheMembersOwnCategoryAndReminders() {
        members.savePreferences(shared.id(), MEMBER, MEMBER_TODO, List.of(15));

        Schedule seen =
                visible.findOverlapping(MEMBER, MONDAY, MONDAY.plusDays(1)).getFirst();

        assertThat(seen.categoryId()).isEqualTo(MEMBER_TODO);
        assertThat(seen.reminderMinutesBeforeList()).containsExactly(15);
        assertThat(seen.externalCalendar().isPresent()).isFalse();
        assertThat(visible.findOverlapping(OWNER, MONDAY, MONDAY.plusDays(1))
                        .getFirst()
                        .categoryId())
                .isEqualTo(OWNER_CATEGORY);
    }

    @Test
    void dropsTheScheduleFromTheListOnceTheMemberLeaves() {
        members.remove(shared.id(), MEMBER);

        assertThat(visible.findOverlapping(MEMBER, MONDAY, MONDAY.plusDays(1))).isEmpty();
    }

    /** 밀린 일은 보는 사람의 마감 카테고리로 가른다 — 소유자가 어느 카테고리에 두었는지는 상관없다. */
    @Test
    void countsASharedScheduleAsOverdueByTheMembersOwnDeadlineCategory() {
        Schedule lastWeek = schedules.save(Schedule.create(OWNER, at("지난주 제출", MONDAY.minusDays(5))));
        members.join(lastWeek.id(), MEMBER, ScheduleRole.EDITOR);
        ListOverdueSchedules overdue =
                new ListOverdueSchedules(visible, userId -> userId.equals(MEMBER) ? Set.of(MEMBER_TODO) : Set.of());

        assertThat(overdue.list(MEMBER, MONDAY).total()).isZero();

        members.savePreferences(lastWeek.id(), MEMBER, MEMBER_TODO, List.of());
        OverdueSchedules found = overdue.list(MEMBER, MONDAY);

        assertThat(found.schedules()).extracting(Schedule::id).containsExactly(lastWeek.id());
        assertThat(found.total()).isEqualTo(1);
    }

    /** 두 쪽을 따로 읽어 합친 페이지를 끝까지 넘겨도 빠지거나 겹치는 것이 없고, 첫 페이지의 전체 수는 둘의 합이다. */
    @Test
    void pagesThroughOwnAndSharedSchedulesTogetherWithoutGapsOrRepeats() {
        List<UUID> expected = new ArrayList<>();
        for (int hour = 0; hour < 6; hour++) {
            boolean joined = hour % 2 == 0;
            Schedule schedule = schedules.save(Schedule.create(
                    joined ? OWNER : MEMBER, at("일정 " + hour, MONDAY.plusDays(1).plusHours(hour))));
            if (joined) {
                members.join(schedule.id(), MEMBER, ScheduleRole.EDITOR);
            }
            expected.add(schedule.id());
        }
        SearchSchedules search = new SearchSchedules(visible, clock);
        ScheduleSearchCriteria upcoming = new ScheduleSearchCriteria("일정", null, SchedulePeriod.UPCOMING);

        List<UUID> walked = new ArrayList<>();
        CursorPage<Schedule> page = search.search(MEMBER, upcoming, null, 4);
        assertThat(page.content()).hasSize(4);
        walked.addAll(page.content().stream().map(Schedule::id).toList());
        while (page.hasNext()) {
            page = search.search(MEMBER, upcoming, page.nextCursor(), 4);
            walked.addAll(page.content().stream().map(Schedule::id).toList());
        }

        assertThat(walked).containsExactlyElementsOf(expected);
        CursorPage<Schedule> everything =
                search.search(MEMBER, new ScheduleSearchCriteria(null, null, SchedulePeriod.UPCOMING), null, 2);
        assertThat(everything.totalElements()).contains(7L);
    }

    @Test
    void pagesTheUpcomingListWithSharedSchedulesInOrder() {
        Schedule mine = schedules.save(Schedule.create(MEMBER, at("내 일정", MONDAY.plusHours(1))));
        ListSchedules list = new ListSchedules(visible, clock);

        CursorPage<Schedule> first = list.list(MEMBER, null, null, 1);
        CursorPage<Schedule> second = list.list(MEMBER, null, first.nextCursor(), 1);

        assertThat(first.content()).extracting(Schedule::id).containsExactly(mine.id());
        assertThat(second.content()).extracting(Schedule::id).containsExactly(shared.id());
        assertThat(second.hasNext()).isFalse();
    }

    /** 검색의 카테고리도 보는 사람의 것이다. */
    @Test
    void filtersSearchByTheMembersOwnCategory() {
        SearchSchedules search = new SearchSchedules(visible, clock);
        ScheduleSearchCriteria byTodo = new ScheduleSearchCriteria(null, MEMBER_TODO, SchedulePeriod.ALL);

        assertThat(search.search(MEMBER, byTodo, null, 10).content()).isEmpty();

        members.savePreferences(shared.id(), MEMBER, MEMBER_TODO, List.of());

        assertThat(search.search(MEMBER, byTodo, null, 10).content())
                .extracting(Schedule::id)
                .containsExactly(shared.id());
        assertThat(search.search(MEMBER, new ScheduleSearchCriteria(null, OWNER_CATEGORY, SchedulePeriod.ALL), null, 10)
                        .content())
                .isEmpty();
    }

    /** 목록의 공유 표시는 내가 공유한 것(함께하는 사람이 있는 것)과 공유받은 것에만 붙는다. */
    @Test
    void marksOnlySharedSchedulesInTheList() {
        Schedule alone = schedules.save(Schedule.create(OWNER, at("혼자", MONDAY.plusHours(2))));

        Map<UUID, SharingBadge> owners = view.badgesOf(OWNER, List.of(shared, alone));
        Map<UUID, SharingBadge> received = view.badgesOf(MEMBER, List.of(shared));

        assertThat(owners).containsOnlyKeys(shared.id());
        assertThat(owners.get(shared.id())).isEqualTo(new SharingBadge(ScheduleRole.OWNER, 1));
        assertThat(received.get(shared.id())).isEqualTo(new SharingBadge(ScheduleRole.VIEWER, 1));
    }

    private static NewSchedule at(String title, OffsetDateTime startAt) {
        return new NewSchedule(
                title,
                null,
                startAt,
                startAt.plusHours(1),
                false,
                "UTC",
                null,
                null,
                OWNER_CATEGORY,
                List.of(),
                null,
                null,
                new ExternalCalendarLink("apple", "evt-" + title),
                List.of());
    }
}
