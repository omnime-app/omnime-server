package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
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
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetQuery;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetView;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 변경·취소가 가리킬 후보를 꺼내는 쿼리.
 *
 * <p><b>이 클래스가 있는 이유는 실제로 죽었기 때문이다.</b> 조건을 끄는 데 {@code :param IS NULL}을
 * 썼더니 Postgres가 그 자리의 파라미터 타입을 알아내지 못해
 * {@code could not determine data type of parameter $2}로 <b>준비 단계에서 통째로 실패했다.</b>
 * 값이 null인지와 무관하게 매번 났으므로 변경·취소가 전부 죽었고, 인메모리 구현으로는 그 어느 것도
 * 드러나지 않는다 — JPQL이 만들어내는 SQL에서만 확인되는 계약이라 실제 Postgres에 건다.
 *
 * <p>조건이 전부 선택이라는 것이 이 쿼리의 성질이므로, <b>끄고 켜는 조합마다 한 번씩</b> 실제로 돌려
 * 본다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class ScheduleTargetQueryTest {

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    private static final OffsetDateTime ANCHOR = OffsetDateTime.parse("2026-09-03T00:00:00Z");
    private static final OffsetDateTime NEXT_DAY = OffsetDateTime.parse("2026-09-04T00:00:00Z");
    private static final OffsetDateTime ON_THE_DAY = OffsetDateTime.parse("2026-09-03T15:00:00Z");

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

    /**
     * 조건을 하나도 주지 않은 조회. <b>여기서 죽었다</b> — 끈 조건의 파라미터 타입을 Postgres가 알아내지
     * 못해 쿼리가 준비되지도 못했다.
     */
    @Test
    void runsWithEveryOptionalConditionTurnedOff() {
        Schedule near = save(schedule("주간 회의", null, ON_THE_DAY));
        Schedule far = save(schedule("먼 회의", null, ANCHOR.plusDays(40)));

        assertThat(idsOf(find(query(null, null, null, null))))
                .as("조건이 없으면 앵커에 가까운 순으로 전부 돌려준다")
                .containsExactly(near.id(), far.id());
    }

    @Test
    void narrowsToTheStatedRange() {
        Schedule onTheDay = save(schedule("주간 회의", null, ON_THE_DAY));
        save(schedule("다음날 회의", null, NEXT_DAY.plusHours(10)));

        assertThat(idsOf(find(query(ANCHOR, NEXT_DAY, null, null)))).containsExactly(onTheDay.id());
    }

    /** 한쪽만 오는 범위도 받아야 한다. "다음주부터 있는 회의"에는 끝이 없다. */
    @Test
    void acceptsAHalfOpenRange() {
        save(schedule("지난 회의", null, ANCHOR.minusDays(5)));
        Schedule later = save(schedule("나중 회의", null, ANCHOR.plusDays(5)));

        assertThat(idsOf(find(query(ANCHOR, null, null, null)))).containsExactly(later.id());
    }

    /** 기간 일정은 시작만 보면 빠진다. "9/5~9/6 워크샵"을 9/6로 좁힌 범위가 그렇다. */
    @Test
    void keepsAnEventThatStartedEarlierButHasNotEnded() {
        Schedule spanning = save(new NewSchedule(
                "워크샵",
                null,
                ANCHOR.minusDays(1),
                ANCHOR.plusHours(6),
                false,
                "UTC",
                null,
                null,
                null,
                List.of(),
                ScheduleRecurrence.NONE,
                null));

        assertThat(idsOf(find(query(ANCHOR, NEXT_DAY, null, null)))).containsExactly(spanning.id());
    }

    /** 반복 계열의 시작 시각은 첫 회차다. 그것만 보면 오래된 계열이 범위에서 빠진다. */
    @Test
    void keepsALivingSeriesThatStartedLongAgo() {
        Schedule weekly = save(schedule("스터디", null, ANCHOR.minusWeeks(3), ScheduleRecurrence.WEEKLY));

        assertThat(idsOf(find(query(ANCHOR, NEXT_DAY, null, null)))).containsExactly(weekly.id());
    }

    /** 월요일에만 도는 계열은 수요일을 말한 요청의 후보가 아니다. 기간을 말하지 않았으면 그대로 남는다. */
    @Test
    void dropsASeriesWithNoOccurrenceInTheStatedRange() {
        Schedule sameWeekday = save(schedule("스터디", null, ANCHOR.minusWeeks(3), ScheduleRecurrence.WEEKLY));
        Schedule otherWeekday =
                save(schedule("주간 회의", null, ANCHOR.minusWeeks(3).plusDays(2), ScheduleRecurrence.WEEKLY));

        assertThat(idsOf(find(query(ANCHOR, NEXT_DAY, null, null)))).containsExactly(sameWeekday.id());
        assertThat(idsOf(find(query(null, null, null, null))))
                .containsExactlyInAnyOrder(sameWeekday.id(), otherWeekday.id());
    }

    /** 며칠째 기념일은 회차가 첫날에서 한참 뒤라 겹침으로 안 걸린다. 기간 끝보다 먼저 시작한 것을 따로 읽는다. */
    @Test
    void findsCountingDaysThatStartedBeforeTheEnd() {
        Schedule counted = save(new NewSchedule(
                "우리 만난 날",
                null,
                ANCHOR.minusDays(90),
                null,
                true,
                "UTC",
                null,
                null,
                null,
                List.of(),
                ScheduleRecurrence.NONE,
                null,
                null,
                List.of(),
                null,
                List.of(100)));
        save(schedule("회의", null, ANCHOR.minusDays(90)));
        save(new NewSchedule(
                "나중에 셀 날",
                null,
                NEXT_DAY.plusDays(1),
                null,
                true,
                "UTC",
                null,
                null,
                null,
                List.of(),
                ScheduleRecurrence.NONE,
                null,
                null,
                List.of(),
                null,
                List.of(100)));

        assertThat(schedules.findCountingDaysStartedBefore(userId, NEXT_DAY))
                .extracting(Schedule::id)
                .containsExactly(counted.id());
    }

    /** 찾을 때의 시각(끝·종일)을 제안에 남기려면 조회가 그것까지 싣는다. */
    @Test
    void carriesTheEndAndAllDayOfEachCandidate() {
        Schedule meeting = save(schedule("주간 회의", null, ON_THE_DAY));

        ScheduleTargetView view = find(query(ANCHOR, NEXT_DAY, null, null)).getFirst();

        assertThat(view.id()).isEqualTo(meeting.id());
        assertThat(view.endAt().toInstant()).isEqualTo(meeting.endAt().toInstant());
        assertThat(view.allDay()).isFalse();
    }

    @Test
    void filtersByLocationWithoutCaringAboutCase() {
        Schedule gangnam = save(schedule("회의", "강남역 스타벅스", ON_THE_DAY));
        save(schedule("회의", "판교", ON_THE_DAY.plusHours(1)));

        assertThat(idsOf(find(query(ANCHOR, NEXT_DAY, "강남", null)))).containsExactly(gangnam.id());
    }

    @Test
    void filtersByAllDay() {
        Schedule allDay = save(new NewSchedule(
                "휴가",
                null,
                ANCHOR,
                ANCHOR.plusDays(1),
                true,
                "UTC",
                null,
                null,
                null,
                List.of(),
                ScheduleRecurrence.NONE,
                null));
        save(schedule("회의", null, ON_THE_DAY));

        assertThat(idsOf(find(query(ANCHOR, NEXT_DAY, null, true)))).containsExactly(allDay.id());
    }

    /**
     * 끝을 말해 주지 않은 일정은 {@code endAt = startAt}으로 저장돼 길이가 0이고, 종일 일정은 그 날
     * 00:00에서 시작한다. "오늘 일정 전부"의 {@code from}이 정확히 00:00이라, 겹침을
     * {@code endAt > from}으로만 보면 <b>그 날의 종일 일정이 하나도 안 잡혔다.</b>
     */
    @Test
    void keepsAZeroLengthAllDayEventThatStartsExactlyAtFrom() {
        Schedule allDay = save(new NewSchedule(
                "엄마 생신",
                null,
                ANCHOR,
                ANCHOR,
                true,
                "UTC",
                null,
                null,
                null,
                List.of(),
                ScheduleRecurrence.NONE,
                null));

        assertThat(idsOf(find(query(ANCHOR, NEXT_DAY, null, null)))).containsExactly(allDay.id());
    }

    /** 그렇다고 범위를 뒤로 넓히지는 않는다. {@code from}에 끝난 일정은 이미 지난 일정이다. */
    @Test
    void dropsAnEventThatEndedExactlyAtFrom() {
        save(new NewSchedule(
                "지난 회의",
                null,
                ANCHOR.minusHours(1),
                ANCHOR,
                false,
                "UTC",
                null,
                null,
                null,
                List.of(),
                ScheduleRecurrence.NONE,
                null));

        assertThat(find(query(ANCHOR, NEXT_DAY, null, null))).isEmpty();
    }

    /** 상한을 넘으면 앵커에서 먼 것부터 잘린다. 명령이 가리킨 날에서 먼 일정은 그 명령이 아닐 가능성이 높다. */
    @Test
    void keepsTheOnesNearestTheAnchorWhenThereAreMoreThanTheLimit() {
        Schedule nearest = save(schedule("가까운 회의", null, ANCHOR.plusHours(1)));
        save(schedule("먼 회의", null, ANCHOR.plusDays(20)));
        save(schedule("더 먼 회의", null, ANCHOR.plusDays(40)));

        List<ScheduleTargetView> found =
                schedules.findTargetCandidates(userId, new ScheduleTargetQuery(null, null, null, null, ANCHOR, 1));

        assertThat(idsOf(found)).containsExactly(nearest.id());
    }

    /**
     * 카테고리는 <b>상한보다 먼저</b> 걸린다. 가까운 일정이 상한만큼 있어도 그 밖의 할 일 일정을 찾는다 — 예전에는
     * 상한만큼 꺼낸 뒤에 걸러서 하나도 남지 않았다.
     */
    @Test
    void findsOnlyTheGivenCategoriesEvenBeyondTheLimit() {
        UUID todo = insertCategory("할 일");
        save(schedule("가까운 할 일", null, ANCHOR.plusHours(1)));
        Schedule far = save(inCategory("발표 준비", ANCHOR.plusDays(20), todo));

        List<ScheduleTargetView> found =
                find(new ScheduleTargetQuery(null, null, null, null, ANCHOR, 1, Set.of(todo), Set.of()));

        assertThat(idsOf(found)).containsExactly(far.id());
    }

    /** 할 일이 아닌 일정은 카테고리가 없는 일정까지 포함한다. 종류를 고르지 않은 일정도 "할 일 아님"이다. */
    @Test
    void leavesOutTheGivenCategoriesButKeepsUncategorized() {
        UUID todo = insertCategory("할 일");
        save(inCategory("발표 준비", ON_THE_DAY, todo));
        Schedule plain = save(schedule("치과", null, ON_THE_DAY.plusHours(1)));

        List<ScheduleTargetView> found =
                find(new ScheduleTargetQuery(null, null, null, null, ANCHOR, 20, Set.of(), Set.of(todo)));

        assertThat(idsOf(found)).containsExactly(plain.id());
    }

    /**
     * 장소도 상한보다 먼저 걸린다. 잠긴 칸이라 SQL로는 못 거르지만, 맞는 것이 모일 때까지 페이지를 넘겨 읽는다.
     */
    @Test
    void findsAScheduleByLocationEvenWhenCloserOnesFillTheLimit() {
        for (int i = 0; i < 3; i++) {
            save(schedule("회의 " + i, "본사", ANCHOR.plusHours(i + 1)));
        }
        Schedule gangnam = save(schedule("회의", "강남 지점", ANCHOR.plusDays(10)));

        List<ScheduleTargetView> found = find(new ScheduleTargetQuery(null, null, "강남", null, ANCHOR, 2));

        assertThat(idsOf(found)).containsExactly(gangnam.id());
    }

    private int nextCategorySlot = 0;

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

    private static NewSchedule inCategory(String title, OffsetDateTime startAt, UUID categoryId) {
        return new NewSchedule(
                title,
                null,
                startAt,
                startAt.plusHours(1),
                false,
                "UTC",
                null,
                null,
                categoryId,
                List.of(),
                ScheduleRecurrence.NONE,
                null);
    }

    private List<ScheduleTargetView> find(ScheduleTargetQuery query) {
        return schedules.findTargetCandidates(userId, query);
    }

    private static ScheduleTargetQuery query(OffsetDateTime from, OffsetDateTime to, String location, Boolean allDay) {
        return new ScheduleTargetQuery(from, to, location, allDay, ANCHOR, 20);
    }

    private static List<UUID> idsOf(List<ScheduleTargetView> found) {
        return found.stream().map(ScheduleTargetView::id).toList();
    }

    private Schedule save(NewSchedule input) {
        return schedules.save(Schedule.create(userId, input));
    }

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

    private static NewSchedule schedule(String title, String location, OffsetDateTime startAt) {
        return schedule(title, location, startAt, ScheduleRecurrence.NONE);
    }

    private static NewSchedule schedule(
            String title, String location, OffsetDateTime startAt, ScheduleRecurrence recurrence) {
        return new NewSchedule(
                title,
                null,
                startAt,
                startAt.plusHours(1),
                false,
                "UTC",
                location,
                null,
                null,
                List.of(),
                recurrence,
                null);
    }
}
