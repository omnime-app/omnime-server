package com.jaeychoi.omnime.infrastructure.persistence.schedule;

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
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleCursor;
import com.jaeychoi.omnime.domain.schedule.model.SchedulePeriod;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSearchCriteria;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.support.common.CursorPage;

/**
 * 검색 쿼리는 JPQL이 만들어내는 SQL에서만 확인할 수 있는 계약을 갖는다 — 대소문자 무시가 Postgres의
 * {@code LOWER()}와 같은 기준인지, 사용자가 넣은 {@code %}가 와일드카드로 새지 않는지, 정렬 방향과
 * 커서 비교 방향이 맞는지. 인메모리 구현으로는 이 중 어느 것도 증명되지 않아 실제 Postgres에 건다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class ScheduleSearchQueryTest {

    private int nextCategorySlot;

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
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

    /** 헤더에 쓰는 값이라 이번 페이지에 실린 개수가 아니라 조건에 맞는 전체 개수여야 한다. */
    @Test
    void countsEveryMatchOnTheFirstPageRegardlessOfLimit() {
        for (int day = 1; day <= 7; day++) {
            save(schedule("검색 대상", null, null, FUTURE.plusDays(day)));
        }
        save(schedule("걸리지 않는 일정", null, null, FUTURE));

        assertThat(search(null, null, SchedulePeriod.UPCOMING, 2).totalElements())
                .contains(8L);
        assertThat(search(null, null, SchedulePeriod.UPCOMING, 100).totalElements())
                .contains(8L);
    }

    /**
     * <b>글자로 찾을 때는 전체 개수를 주지 않는다.</b> 제목·장소·설명이 잠긴 칸으로 옮겨 가면서
     * 글자 조건이 SQL에서 빠졌고, DB가 셀 수 있는 것은 "종류·기간에 맞는 수"뿐이다. 그것을
     * "찾은 수"라고 말하면 틀린 말이 된다 — <b>없는 숫자를 지어내느니 안 보이는 편이 낫다.</b>
     */
    @Test
    void aTextSearchCarriesNoTotal() {
        for (int day = 1; day <= 3; day++) {
            save(schedule("검색 대상", null, null, FUTURE.plusDays(day)));
        }

        CursorPage<Schedule> found = search("검색 대상", null, SchedulePeriod.UPCOMING, 100);

        assertThat(found.content()).hasSize(3);
        assertThat(found.totalElements()).isEmpty();
    }

    /** 개수와 목록이 어긋나면 헤더가 거짓말을 한다. 조건절을 한 곳에서 공유하는 이유다. */
    @Test
    void theCountMatchesTheNumberOfRowsAFullPagingWalkReturns() {
        for (int day = 1; day <= 5; day++) {
            save(schedule("회의", null, null, FUTURE.plusDays(day)));
            save(schedule("회의", null, null, PAST.minusDays(day)));
        }
        save(schedule("치과", null, null, FUTURE));

        List<UUID> walked = collectAllPages("회의", SchedulePeriod.ALL, 3);

        // 글자 검색에는 셀 값이 없으므로(aTextSearchCarriesNoTotal) 여기서 보는 것은 **페이지를
        // 끝까지 걸었을 때 빠지거나 겹치는 것이 없는지**다. 거르는 일이 SQL에서 앱으로 내려온 뒤로
        // 이것이 커서의 유일한 보증이다.
        assertThat(walked).hasSize(10).doesNotHaveDuplicates();
    }

    /** 이어지는 페이지는 세지 않는다. 헤더에 쓰는 값이라 첫 페이지에 한 번이면 된다. */
    @Test
    void countsOnlyOnTheFirstPage() {
        for (int day = 1; day <= 4; day++) {
            save(schedule("회의", null, null, FUTURE.plusDays(day)));
        }

        CursorPage<Schedule> firstPage = search("회의", null, SchedulePeriod.UPCOMING, 2);
        CursorPage<Schedule> secondPage = schedules.searchAfterCursor(
                userId,
                new ScheduleSearchCriteria("회의", null, SchedulePeriod.UPCOMING),
                ScheduleCursor.decode(firstPage.nextCursor()),
                2);

        assertThat(secondPage.content()).isNotEmpty();
        assertThat(secondPage.totalElements()).as("이어지는 페이지는 언제나 세지 않는다").isEmpty();
    }

    @Test
    void theCountRespectsEveryFilterAndTheirCombination() {
        UUID healthId = insertCategory("건강");
        save(schedule("치과 검진", null, null, FUTURE, healthId, ScheduleRecurrence.NONE, null));
        save(schedule("치과 검진", null, null, FUTURE.plusDays(1), healthId, ScheduleRecurrence.NONE, null));
        save(schedule("치과 검진", null, null, PAST, healthId, ScheduleRecurrence.NONE, null));
        save(schedule("치과 검진", null, null, FUTURE));
        save(schedule("팀 회의", null, null, FUTURE, healthId, ScheduleRecurrence.NONE, null));

        assertThat(search(null, null, SchedulePeriod.ALL).totalElements()).contains(5L);
        assertThat(search(null, healthId, SchedulePeriod.ALL).totalElements()).contains(4L);
        assertThat(search(null, null, SchedulePeriod.UPCOMING).totalElements()).contains(4L);
        assertThat(search(null, healthId, SchedulePeriod.UPCOMING).totalElements())
                .contains(3L);

        // 글자가 끼면 세지 않는다. 대신 **목록이 맞는지**로 확인한다.
        assertThat(search("치과", null, SchedulePeriod.ALL, 100).content()).hasSize(4);
        assertThat(search("치과", healthId, SchedulePeriod.UPCOMING, 100).content())
                .hasSize(2);
    }

    /** 거르는 일이 앱으로 내려와도 <b>남의 일정은 애초에 읽히지 않는다</b> — user_id는 SQL에 남아 있다. */
    @Test
    void aSearchNeverReachesAnotherUsersSchedules() {
        UUID otherUserId = insertUser();
        save(schedule("치과 예약", null, null, FUTURE));
        schedules.save(Schedule.create(otherUserId, schedule("치과 예약", null, null, FUTURE)));
        schedules.save(Schedule.create(otherUserId, schedule("치과 예약", null, null, PAST)));

        assertThat(search("치과", null, SchedulePeriod.ALL, 100).content()).hasSize(1);
        assertThat(search(null, null, SchedulePeriod.ALL).totalElements()).contains(1L);
    }

    /** 목록 조회는 총 개수를 세지 않는다. 캘린더 페이징이 매 호출마다 COUNT(*)를 물면 안 된다. */
    @Test
    void theListQueryCarriesNoTotal() {
        save(schedule("회의", null, null, FUTURE));

        assertThat(schedules.findFromAnchor(userId, ANCHOR, 20).totalElements()).isEmpty();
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
                    ScheduleCursor.decode(page.nextCursor()),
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

    /** 닉네임은 사용자 사이에서 유일하다. 한 테스트가 두 사용자를 넣으므로 id에서 이름을 만든다. */
    private UUID insertUser() {
        UUID id = UUID.randomUUID();
        entityManager
                .createNativeQuery("INSERT INTO users (id, nickname, timezone) VALUES (:id, :nickname, :timezone)")
                .setParameter("id", id)
                .setParameter("nickname", "재영-" + id)
                .setParameter("timezone", "Asia/Seoul")
                .executeUpdate();
        return id;
    }

    /** {@code sort_order}는 사용자당 유일한 자리 번호다. 부를 때마다 다음 자리를 집는다. */
    private UUID insertCategory(String name) {
        UUID id = UUID.randomUUID();
        entityManager
                .createNativeQuery(
                        """
                        INSERT INTO schedule_categories (id, user_id, name, color, sort_order)
                        VALUES (:id, :userId, :name, :color, :slot)
                        """)
                .setParameter("id", id)
                .setParameter("userId", userId)
                .setParameter("name", name)
                .setParameter("color", "#6366F2")
                .setParameter("slot", nextCategorySlot++)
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
