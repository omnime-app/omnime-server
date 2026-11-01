package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleCursor;
import com.jaeychoi.omnime.domain.schedule.model.SchedulePeriod;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSearchCriteria;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenField;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenFields;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMember;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.support.common.CursorPage;

/**
 * 함께하는 일정의 목록 쿼리를 실제 Postgres에 건다. 소유 쿼리와 조건이 같아야 하므로 <b>같은 일정을 두 길로 읽어 맞춰 본다</b> —
 * 소유자로 읽은 것과 일정 id로 읽은 것이 같으면 조건이 어긋나지 않은 것이다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class JpaJoinedScheduleQueriesTest {

    private static final OffsetDateTime MONDAY = OffsetDateTime.parse("2026-09-28T00:00:00+09:00");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private ScheduleJpaRepository scheduleJpaRepository;

    @Autowired
    private ScheduleReminderJpaRepository reminderJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;

    private JpaScheduleRepository schedules;
    private JdbcScheduleMembers members;
    private UUID owner;
    private UUID member;
    private UUID category;

    @BeforeEach
    void setUp() {
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);
        schedules = new JpaScheduleRepository(scheduleJpaRepository, reminderJpaRepository, transactions);
        members = new JdbcScheduleMembers(new NamedParameterJdbcTemplate(jdbc), transactions);
        owner = user("소유자");
        member = user("민수");
        category = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO schedule_categories (id, user_id, name, color, sort_order, type)"
                        + " VALUES (?, ?, '할 일', '#6366F2', 0, 'TODO')",
                category,
                owner);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", owner, member);
    }

    /** 기간 겹침: 기간 안의 일정, 오래전에 시작한 매주 계열, 며칠째 기념일을 두 길이 똑같이 고른다. */
    @Test
    void picksTheSameSchedulesForARangeAsTheOwnersQuery() {
        List<UUID> ids = List.of(
                save(single("기간 안", MONDAY.plusHours(10))).id(),
                save(single("기간 밖", MONDAY.plusDays(20))).id(),
                save(weeklySince(MONDAY.minusMonths(6))).id(),
                save(counting(MONDAY.minusDays(99))).id());
        OffsetDateTime from = MONDAY;
        OffsetDateTime to = MONDAY.plusDays(7);

        assertThat(schedules.findOverlapping(ids, from, to))
                .extracting(Schedule::id)
                .containsExactlyElementsOf(schedules.findOverlapping(owner, from, to).stream()
                        .map(Schedule::id)
                        .toList())
                .hasSize(2);
        assertThat(schedules.findCountingDaysStartedBefore(ids, to))
                .extracting(Schedule::id)
                .containsExactlyElementsOf(schedules.findCountingDaysStartedBefore(owner, to).stream()
                        .map(Schedule::id)
                        .toList())
                .hasSize(1);
    }

    @Test
    void readsOnlyTheGivenSchedules() {
        Schedule asked = save(single("함께", MONDAY.plusHours(10)));
        save(single("안 물은 것", MONDAY.plusHours(11)));

        assertThat(schedules.findOverlapping(List.of(asked.id()), MONDAY, MONDAY.plusDays(1)))
                .extracting(Schedule::id)
                .containsExactly(asked.id());
    }

    @Test
    void findsOverdueSchedulesTheSameWayWithoutLookingAtTheCategory() {
        Schedule late = save(single("지난주 제출", MONDAY.minusDays(5), category));
        Schedule done = save(single("끝낸 것", MONDAY.minusDays(4), category));
        jdbc.update(
                "INSERT INTO schedule_checks (schedule_id, occurred_on, user_id) VALUES (?, ?, ?)",
                done.id(),
                MONDAY.minusDays(4).toLocalDate(),
                done.userId());
        List<UUID> ids = List.of(late.id(), done.id());
        OffsetDateTime since = MONDAY.minusDays(90);

        assertThat(schedules.findOverdue(ids, since, MONDAY, 10))
                .extracting(Schedule::id)
                .containsExactly(late.id())
                .containsExactlyElementsOf(schedules.findOverdue(owner, Set.of(category), since, MONDAY, 10).stream()
                        .map(Schedule::id)
                        .toList());
        assertThat(schedules.countOverdue(ids, since, MONDAY)).isEqualTo(1);
    }

    /** 제목은 잠긴 칸이라 풀어서 거른다. 함께하는 일정도 같은 길을 지나고, 커서로 이어 읽는다. */
    @Test
    void searchesTheGivenSchedulesByDecryptedTextAndPagesWithACursor() {
        List<UUID> ids = new ArrayList<>();
        for (int hour = 0; hour < 3; hour++) {
            ids.add(save(single("팀 회의 " + hour, MONDAY.plusHours(hour))).id());
        }
        ids.add(save(single("점심", MONDAY.plusHours(5))).id());
        OffsetDateTime anchor = MONDAY.minusDays(1);
        ScheduleSearchCriteria meetings = new ScheduleSearchCriteria("회의", null, SchedulePeriod.UPCOMING);

        CursorPage<Schedule> first = schedules.search(ids, Map.of(), meetings, anchor, 2);
        CursorPage<Schedule> second =
                schedules.searchAfterCursor(ids, Map.of(), meetings, ScheduleCursor.decode(first.nextCursor()), 2);

        assertThat(first.content()).extracting(Schedule::title).containsExactly("팀 회의 0", "팀 회의 1");
        assertThat(second.content()).extracting(Schedule::title).containsExactly("팀 회의 2");
        assertThat(second.hasNext()).isFalse();
        assertThat(schedules
                        .search(
                                ids,
                                Map.of(),
                                new ScheduleSearchCriteria(null, null, SchedulePeriod.UPCOMING),
                                anchor,
                                1)
                        .totalElements())
                .contains(4L);
    }

    /** 보는 사람에게 가린 메모·장소에서는 찾지 않는다 — 찾으면 "가린 메모에 이 말이 있다"가 결과로 드러난다. */
    @Test
    void searchesNeitherTheMemoNorTheLocationHiddenFromTheViewer() {
        OffsetDateTime startAt = MONDAY.plusHours(1);
        Schedule noted = save(new NewSchedule(
                "모임", "계좌 1234", startAt, startAt.plusHours(1), false, "Asia/Seoul", "강남역", null, List.of()));
        List<UUID> ids = List.of(noted.id());
        OffsetDateTime anchor = MONDAY.minusDays(1);

        assertThat(schedules.search(ids, Map.of(), criteria("계좌"), anchor, 10).content())
                .hasSize(1);
        assertThat(schedules
                        .search(ids, Map.of(noted.id(), hiding(HiddenField.MEMO)), criteria("계좌"), anchor, 10)
                        .content())
                .isEmpty();
        assertThat(schedules
                        .search(ids, Map.of(noted.id(), hiding(HiddenField.LOCATION)), criteria("강남"), anchor, 10)
                        .content())
                .isEmpty();
        assertThat(schedules
                        .search(ids, Map.of(noted.id(), hiding(HiddenField.MEMO)), criteria("모임"), anchor, 10)
                        .content())
                .hasSize(1);
    }

    private static ScheduleSearchCriteria criteria(String text) {
        return new ScheduleSearchCriteria(text, null, SchedulePeriod.UPCOMING);
    }

    private static HiddenFields hiding(HiddenField field) {
        return HiddenFields.of(List.of(field));
    }

    @Test
    void pagesUpcomingSchedulesFromAnAnchor() {
        Schedule past = save(single("지난 것", MONDAY.minusDays(2)));
        Schedule next = save(single("다음 것", MONDAY.plusHours(1)));
        Schedule later = save(single("그다음", MONDAY.plusHours(2)));
        List<UUID> ids = List.of(past.id(), next.id(), later.id());

        CursorPage<Schedule> first = schedules.findFromAnchor(ids, MONDAY, 1);
        CursorPage<Schedule> second = schedules.findAfterCursor(ids, ScheduleCursor.decode(first.nextCursor()), 1);

        assertThat(first.content()).extracting(Schedule::id).containsExactly(next.id());
        assertThat(second.content()).extracting(Schedule::id).containsExactly(later.id());
        assertThat(second.hasNext()).isFalse();
    }

    @Test
    void listsWhatAPersonHasJoinedWithTheirOwnReminders() {
        Schedule meeting = save(single("함께 회의", MONDAY.plusHours(10)));
        Schedule dinner = save(single("저녁", MONDAY.plusHours(19)));
        join(meeting.id(), "EDITOR");
        join(dinner.id(), "VIEWER");
        members.savePreferences(meeting.id(), member, null, List.of(30, 10));

        assertThat(members.joinedBy(member))
                .extracting(ScheduleMember::scheduleId, ScheduleMember::role, ScheduleMember::reminderMinutesBeforeList)
                .containsExactlyInAnyOrder(
                        tuple(meeting.id(), ScheduleRole.EDITOR, List.of(10, 30)),
                        tuple(dinner.id(), ScheduleRole.VIEWER, List.of()));
        assertThat(members.joinedBy(owner)).isEmpty();
    }

    private Schedule save(NewSchedule input) {
        return schedules.save(Schedule.create(owner, input));
    }

    private static NewSchedule single(String title, OffsetDateTime startAt) {
        return single(title, startAt, null);
    }

    private static NewSchedule single(String title, OffsetDateTime startAt, UUID categoryId) {
        return new NewSchedule(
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
                ScheduleRecurrence.NONE,
                null);
    }

    private static NewSchedule weeklySince(OffsetDateTime startAt) {
        return new NewSchedule(
                "매주 회의",
                null,
                startAt,
                startAt.plusHours(1),
                false,
                "Asia/Seoul",
                null,
                null,
                null,
                List.of(),
                ScheduleRecurrence.WEEKLY,
                null);
    }

    private static NewSchedule counting(OffsetDateTime startAt) {
        return new NewSchedule(
                "사귄 날",
                null,
                startAt,
                null,
                true,
                "Asia/Seoul",
                null,
                null,
                null,
                List.of(),
                ScheduleRecurrence.NONE,
                null,
                null,
                List.of(),
                null,
                List.of(100));
    }

    private void join(UUID scheduleId, String role) {
        jdbc.update(
                "INSERT INTO schedule_members (schedule_id, user_id, role, joined_at) VALUES (?, ?, ?, NOW())",
                scheduleId,
                member,
                role);
    }

    private UUID user(String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", id, name + "-" + id);
        return id;
    }
}
