package com.jaeychoi.omnime.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.schedule.CursorPage;
import com.jaeychoi.omnime.domain.schedule.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.Schedule;
import com.jaeychoi.omnime.domain.schedule.SchedulePeriod;
import com.jaeychoi.omnime.domain.schedule.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.ScheduleSearchCriteria;

/**
 * 검색 쿼리는 JPQL이 만들어내는 SQL에서만 확인할 수 있는 계약을 갖는다 — 대소문자 무시가 Postgres의
 * {@code LOWER()}와 같은 기준인지, 사용자가 넣은 {@code %}가 와일드카드로 새지 않는지, 정렬 방향과
 * 커서 비교 방향이 맞는지. 인메모리 구현으로는 이 중 어느 것도 증명되지 않아 실제 Postgres에 건다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class ScheduleSearchQueryTest {

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.flyway.enabled", () -> true);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    private static final OffsetDateTime ANCHOR = OffsetDateTime.parse("2026-08-29T00:00:00Z");
    private static final OffsetDateTime PAST = OffsetDateTime.parse("2026-08-01T09:00:00Z");
    private static final OffsetDateTime FUTURE = OffsetDateTime.parse("2026-09-01T09:00:00Z");

    @Autowired
    private ScheduleJpaRepository scheduleJpaRepository;

    @Autowired
    private ScheduleReminderJpaRepository reminderJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager entityManager;

    private ScheduleRepository schedules;
    private UUID userId;

    @BeforeEach
    void setUp() {
        schedules = new JpaScheduleRepository(
                scheduleJpaRepository, reminderJpaRepository, new TransactionTemplate(transactionManager));
        userId = insertUser();
    }

    @Test
    void matchesTitleLocationAndDescriptionIgnoringCase() {
        Schedule byTitle = save(schedule("Daily Standup", null, null, FUTURE));
        Schedule byLocation = save(schedule("정기 검진", null, "연세STANDUP치과", FUTURE));
        Schedule byDescription = save(schedule("외출", "standup 끝나고 이동", null, FUTURE));
        save(schedule("팀 회의", "분기 계획", "회의실 A", FUTURE));

        assertThat(idsOf(search("StAnDuP", null, SchedulePeriod.ALL)))
                .containsExactlyInAnyOrder(byTitle.id(), byLocation.id(), byDescription.id());
    }

    /** {@code %}와 {@code _}가 와일드카드로 새면 아무 일정이나 다 걸린다. */
    @Test
    void treatsWildcardCharactersInQueryTextAsLiterals() {
        Schedule discount = save(schedule("할인 20% 쿠폰 만료", null, null, FUTURE));
        Schedule underscore = save(schedule("build_all 배포", null, null, FUTURE));
        save(schedule("팀 회의", null, null, FUTURE));

        assertThat(idsOf(search("20%", null, SchedulePeriod.ALL))).containsExactly(discount.id());
        assertThat(idsOf(search("%", null, SchedulePeriod.ALL))).containsExactly(discount.id());
        assertThat(idsOf(search("_", null, SchedulePeriod.ALL))).containsExactly(underscore.id());
        assertThat(idsOf(search("build_all", null, SchedulePeriod.ALL))).containsExactly(underscore.id());
        assertThat(idsOf(search("buildxall", null, SchedulePeriod.ALL))).isEmpty();
    }

    /** 검색어는 바인딩 파라미터로만 들어간다. SQL 조각을 넣어도 그냥 찾는 문자열이다. */
    @Test
    void treatsSqlFragmentsInQueryTextAsLiterals() {
        Schedule quoted = save(schedule("' OR 1=1 --", null, null, FUTURE));
        save(schedule("팀 회의", null, null, FUTURE));

        assertThat(idsOf(search("' OR 1=1 --", null, SchedulePeriod.ALL))).containsExactly(quoted.id());
        assertThat(idsOf(search("'; DROP TABLE schedules; --", null, SchedulePeriod.ALL)))
                .isEmpty();
        assertThat(scheduleJpaRepository.count()).isEqualTo(2);
    }

    @Test
    void neverReturnsAnotherUsersSchedules() {
        UUID otherUserId = insertUser();
        Schedule mine = save(schedule("치과 예약", null, null, FUTURE));
        schedules.save(Schedule.create(otherUserId, schedule("치과 예약", null, null, FUTURE)));

        assertThat(idsOf(search("치과", null, SchedulePeriod.ALL))).containsExactly(mine.id());
        assertThat(idsOf(search(null, null, SchedulePeriod.ALL))).containsExactly(mine.id());
        assertThat(idsOf(search(null, null, SchedulePeriod.UPCOMING))).containsExactly(mine.id());
    }

    @Test
    void filtersByCategory() {
        UUID workId = insertCategory("업무");
        insertCategory("건강");
        Schedule work = save(schedule("팀 회의", null, null, FUTURE, workId, ScheduleRecurrence.NONE, null));
        save(schedule("치과", null, null, FUTURE));

        assertThat(idsOf(search(null, workId, SchedulePeriod.ALL))).containsExactly(work.id());
    }

    @Test
    void combinesTextCategoryAndPeriodWithAnd() {
        UUID healthId = insertCategory("건강");
        Schedule wanted = save(schedule("치과 정기 검진", null, null, FUTURE, healthId, ScheduleRecurrence.NONE, null));
        save(schedule("치과 정기 검진", null, null, PAST, healthId, ScheduleRecurrence.NONE, null));
        save(schedule("치과 정기 검진", null, null, FUTURE));
        save(schedule("팀 회의", null, null, FUTURE, healthId, ScheduleRecurrence.NONE, null));

        assertThat(idsOf(search("치과", healthId, SchedulePeriod.UPCOMING))).containsExactly(wanted.id());
    }

    /**
     * 계열 행의 {@code startAt}은 첫 회차의 시각일 뿐이다. 그것만으로 판정하면 아직 매주 돌고 있는
     * 계열이 {@code PAST}로 빠져 "다가오는 일정" 검색에서 사라진다.
     */
    @Test
    void keepsARunningRecurringSeriesInUpcoming() {
        Schedule endless = save(schedule("주간 스탠드업", null, null, PAST, null, ScheduleRecurrence.WEEKLY, null));
        Schedule finished =
                save(schedule("끝난 스터디", null, null, PAST, null, ScheduleRecurrence.WEEKLY, PAST.plusDays(7)));
        Schedule single = save(schedule("지난 회의", null, null, PAST));

        assertThat(idsOf(search(null, null, SchedulePeriod.UPCOMING))).containsExactly(endless.id());
        assertThat(idsOf(search(null, null, SchedulePeriod.PAST)))
                .containsExactlyInAnyOrder(finished.id(), single.id());
    }

    @Test
    void ordersUpcomingAscendingAndTheRestDescending() {
        Schedule oldest = save(schedule("회의", null, null, PAST.minusDays(10)));
        Schedule older = save(schedule("회의", null, null, PAST));
        Schedule soon = save(schedule("회의", null, null, FUTURE));
        Schedule later = save(schedule("회의", null, null, FUTURE.plusDays(10)));

        assertThat(idsOf(search("회의", null, SchedulePeriod.UPCOMING))).containsExactly(soon.id(), later.id());
        assertThat(idsOf(search("회의", null, SchedulePeriod.PAST))).containsExactly(older.id(), oldest.id());
        assertThat(idsOf(search("회의", null, SchedulePeriod.ALL)))
                .containsExactly(later.id(), soon.id(), older.id(), oldest.id());
    }

    /** 같은 시각에 시작하는 일정을 섞어 id 타이브레이커까지 함께 고정한다. */
    @Test
    void pagesAscendingAcrossACursorBoundaryWithoutDuplicatesOrGaps() {
        for (int day = 1; day <= 3; day++) {
            save(schedule("검색 대상", null, null, FUTURE.plusDays(day)));
            save(schedule("검색 대상", null, null, FUTURE.plusDays(day)));
        }
        save(schedule("걸리지 않는 일정", null, null, FUTURE));

        List<UUID> expected = idsOf(search("검색 대상", null, SchedulePeriod.UPCOMING));

        assertThat(expected).hasSize(6);
        assertThat(collectAllPages("검색 대상", SchedulePeriod.UPCOMING, 2)).containsExactlyElementsOf(expected);
    }

    @Test
    void pagesDescendingAcrossACursorBoundaryWithoutDuplicatesOrGaps() {
        for (int day = 1; day <= 3; day++) {
            save(schedule("검색 대상", null, null, PAST.minusDays(day)));
            save(schedule("검색 대상", null, null, PAST.minusDays(day)));
        }

        List<UUID> expected = idsOf(search("검색 대상", null, SchedulePeriod.ALL));

        assertThat(expected).hasSize(6);
        assertThat(collectAllPages("검색 대상", SchedulePeriod.ALL, 2)).containsExactlyElementsOf(expected);
    }

    @Test
    void returnsEverythingPagedWhenNoFilterIsGiven() {
        for (int day = 1; day <= 3; day++) {
            save(schedule("일정 " + day, null, null, FUTURE.plusDays(day)));
        }

        CursorPage<Schedule> page = search(null, null, SchedulePeriod.ALL, 2);

        assertThat(page.content()).hasSize(2);
        assertThat(page.hasNext()).isTrue();
        assertThat(page.nextCursor()).isNotNull();
    }

    private List<UUID> collectAllPages(String text, SchedulePeriod period, int limit) {
        List<UUID> collected = new ArrayList<>();
        CursorPage<Schedule> page = search(text, null, period, limit);
        while (true) {
            page.content().forEach(schedule -> collected.add(schedule.id()));
            if (!page.hasNext()) {
                return collected;
            }
            page = schedules.searchAfterCursor(
                    userId,
                    new ScheduleSearchCriteria(text, null, period),
                    com.jaeychoi.omnime.domain.schedule.ScheduleCursor.decode(page.nextCursor()),
                    limit);
        }
    }

    private CursorPage<Schedule> search(String text, UUID categoryId, SchedulePeriod period) {
        return search(text, categoryId, period, 20);
    }

    private CursorPage<Schedule> search(String text, UUID categoryId, SchedulePeriod period, int limit) {
        return schedules.search(userId, new ScheduleSearchCriteria(text, categoryId, period), ANCHOR, limit);
    }

    private static List<UUID> idsOf(CursorPage<Schedule> page) {
        return page.content().stream().map(Schedule::id).toList();
    }

    private Schedule save(NewSchedule input) {
        return schedules.save(Schedule.create(userId, input));
    }

    private UUID insertUser() {
        UUID id = UUID.randomUUID();
        entityManager
                .createNativeQuery("INSERT INTO users (id, nickname, timezone) VALUES (:id, :nickname, :timezone)")
                .setParameter("id", id)
                .setParameter("nickname", "재영")
                .setParameter("timezone", "Asia/Seoul")
                .executeUpdate();
        return id;
    }

    private UUID insertCategory(String name) {
        UUID id = UUID.randomUUID();
        entityManager
                .createNativeQuery(
                        """
                        INSERT INTO schedule_categories (id, user_id, name, color, sort_order)
                        VALUES (:id, :userId, :name, :color, 0)
                        """)
                .setParameter("id", id)
                .setParameter("userId", userId)
                .setParameter("name", name)
                .setParameter("color", "#6366F2")
                .executeUpdate();
        return id;
    }

    private static NewSchedule schedule(String title, String description, String location, OffsetDateTime startAt) {
        return schedule(title, description, location, startAt, null, ScheduleRecurrence.NONE, null);
    }

    private static NewSchedule schedule(
            String title,
            String description,
            String location,
            OffsetDateTime startAt,
            UUID categoryId,
            ScheduleRecurrence recurrence,
            OffsetDateTime recurrenceEndAt) {
        return new NewSchedule(
                title,
                description,
                startAt,
                startAt.plusHours(1),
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
