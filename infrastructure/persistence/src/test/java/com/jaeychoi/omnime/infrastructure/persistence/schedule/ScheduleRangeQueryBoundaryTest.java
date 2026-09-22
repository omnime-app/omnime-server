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
import com.jaeychoi.omnime.domain.schedule.model.SchedulePeriod;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSearchCriteria;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/**
 * 범위 조건이 든 쿼리의 <b>양 끝 한 점</b>을 고정한다. 겹침도 기간도 결국 부등호 하나로 갈리는데, 그
 * 부등호가 등호를 품는지는 JPQL을 읽어서 알 수 없고 인메모리 구현으로는 아예 드러나지 않는다 —
 * 자바에서 {@code endAt}이 {@code null}인 일정은 그냥 {@code null}이지만, SQL에서는 {@code COALESCE}가
 * 그 자리를 {@code startAt}으로 메워 <b>길이 0짜리 일정</b>으로 둔갑시킨다. 오늘 종일 일정이 통째로
 * 누락된 것이 정확히 이 자리였다.
 *
 * <p>{@link ScheduleTargetQueryTest}·{@link ScheduleSearchQueryTest}가 이미 세워 둔 경계는 다시
 * 세우지 않는다. 여기는 {@code findOverlapping}과 {@code findFromAnchor}, 즉 달력이 쓰는 두 쿼리다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class ScheduleRangeQueryBoundaryTest {

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    /** 달력 한 칸의 시작. 종일 일정이 정확히 이 시각에서 시작하므로 데이터와 경계가 겹친다. */
    private static final OffsetDateTime FROM = OffsetDateTime.parse("2026-09-07T00:00:00Z");

    private static final OffsetDateTime TO = OffsetDateTime.parse("2026-09-14T00:00:00Z");

    /** timestamptz의 해상도는 마이크로초다. "바로 옆 한 점"을 나노초로 적으면 저장되면서 사라진다. */
    private static final long ONE_MICROSECOND_IN_NANOS = 1_000L;

    @Autowired
    private ScheduleJpaRepository scheduleJpaRepository;

    @Autowired
    private ScheduleReminderJpaRepository reminderJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private DataCipher cipher;

    private ScheduleRepository schedules;
    private UUID userId;

    @BeforeEach
    void setUp() {
        schedules = new JpaScheduleRepository(
                scheduleJpaRepository, reminderJpaRepository, new TransactionTemplate(transactionManager));
        userId = insertUser();
    }

    /**
     * 기간 조회는 반개구간 {@code [from, to)}다. 두 끝을 모두 품으면 달력의 이웃한 두 칸이 경계에서
     * 시작하는 일정을 <b>둘 다</b> 그려 같은 일정이 두 주에 나온다.
     */
    @Test
    void keepsAnEventStartingExactlyAtFromAndDropsOneStartingExactlyAtTo() {
        Schedule atFrom = save(timed("경계에서 시작", FROM, FROM.plusHours(1)));
        Schedule justBeforeTo = save(timed("끝 직전 시작", TO.minusNanos(ONE_MICROSECOND_IN_NANOS), TO.plusHours(1)));
        save(timed("다음 칸의 일정", TO, TO.plusHours(1)));

        assertThat(idsOf(schedules.findOverlapping(userId, FROM, TO)))
                .as("from은 품고 to는 품지 않는다")
                .containsExactly(atFrom.id(), justBeforeTo.id());
    }

    /**
     * {@code from}에 끝난 일정은 이미 지난 일정이라 빠져야 하지만, <b>끝 시각이 없는 종일 일정</b>은
     * {@code COALESCE}가 그 자리를 {@code startAt}으로 메우는 바람에 같은 모양이 된다. 끝 조건만 보면
     * 그 날 00:00에서 시작하는 종일 일정이 그 날 달력에서 통째로 사라진다.
     */
    @Test
    void dropsAnEventThatEndedExactlyAtFromButKeepsAnAllDayOneWithNoEndAtThatStartsThere() {
        save(timed("직전에 끝난 회의", FROM.minusHours(1), FROM));
        Schedule allDay = save(allDayWithoutEnd("엄마 생신", FROM));

        assertThat(idsOf(schedules.findOverlapping(userId, FROM, TO)))
                .as("끝 시각을 말해 주지 않은 것과 이미 끝난 것은 다르다")
                .containsExactly(allDay.id());
    }

    /**
     * 시각 하나를 찍어 둔 길이 0짜리 일정({@code endAt == startAt})은 유효하다. 겹침을
     * {@code endAt > from}으로만 재면 이 일정은 어느 기간과도 겹치지 않아 <b>영원히 조회되지 않는다.</b>
     */
    @Test
    void keepsAZeroLengthEventAtFromAndInsideTheRangeButDropsOneAtTo() {
        Schedule atFrom = save(timed("정각 알림", FROM, FROM));
        Schedule inside = save(timed("중간 알림", FROM.plusDays(3), FROM.plusDays(3)));
        save(timed("다음 칸 알림", TO, TO));

        assertThat(idsOf(schedules.findOverlapping(userId, FROM, TO)))
                .as("길이가 0이어도 그 한 점이 기간 안이면 겹친다")
                .containsExactly(atFrom.id(), inside.id());
    }

    /**
     * 끝 시각이 없는 일정과 시작과 끝이 같은 일정은 {@code COALESCE} 뒤에서 같은 행이 된다. 두 가지가
     * 실제로 같게 다뤄지는지 한 번 못 박아 둔다 — 한쪽만 살아남으면 종일 일정과 시각 알림이 달력에서
     * 서로 다르게 보인다.
     */
    @Test
    void treatsAMissingEndAtExactlyLikeAZeroLengthEvent() {
        OffsetDateTime inside = FROM.plusDays(2);
        Schedule withoutEnd = save(allDayWithoutEnd("끝 없는 종일", inside));
        Schedule zeroLength = save(timed("길이 0", inside, inside));

        assertThat(idsOf(schedules.findOverlapping(userId, FROM, TO)))
                .as("빈 끝과 길이 0은 같은 판정을 받는다")
                .containsExactlyInAnyOrder(withoutEnd.id(), zeroLength.id());
    }

    /** 기간을 가로지르는 일정은 세 가지 모양으로 온다 — 통째로 덮는 것, 앞을 물고 들어오는 것, 뒤로 넘어가는 것. */
    @Test
    void keepsAnEventThatSpansTheWholeRangeAndOnesThatCrossEitherEdge() {
        Schedule spanning = save(timed("장기 출장", FROM.minusDays(10), TO.plusDays(10)));
        Schedule crossingFrom = save(timed("앞을 물고 들어옴", FROM.minusDays(1), FROM.plusHours(1)));
        Schedule crossingTo = save(timed("뒤로 넘어감", TO.minusHours(1), TO.plusDays(1)));

        assertThat(idsOf(schedules.findOverlapping(userId, FROM, TO)))
                .as("경계를 걸친 일정은 모두 그 칸의 일정이다")
                .containsExactly(spanning.id(), crossingFrom.id(), crossingTo.id());
    }

    @Test
    void dropsEventsThatLieEntirelyOutsideTheRange() {
        save(timed("한참 전", FROM.minusDays(30), FROM.minusDays(29)));
        save(timed("한참 후", TO.plusDays(29), TO.plusDays(30)));

        assertThat(schedules.findOverlapping(userId, FROM, TO)).isEmpty();
    }

    /**
     * 반복 계열의 {@code startAt}은 첫 회차라 겹침으로는 판정할 수 없고 {@code recurrenceEndAt}이 대신
     * 판정한다. 그 경계가 등호를 놓치면 <b>마지막 회차가 있는 날</b>의 달력에서 계열이 사라진다.
     */
    @Test
    void keepsASeriesEndingExactlyAtFromAndDropsOneThatEndedAMicrosecondEarlier() {
        Schedule endsAtFrom = save(series("끝나는 주의 스터디", FROM.minusDays(30), FROM));
        save(series("직전에 끝난 스터디", FROM.minusDays(30), FROM.minusNanos(ONE_MICROSECOND_IN_NANOS)));

        assertThat(idsOf(schedules.findOverlapping(userId, FROM, TO)))
                .as("계열이 살아 있는 마지막 한 점까지 남긴다")
                .containsExactly(endsAtFrom.id());
    }

    /** {@code recurrenceEndAt}이 비어 있으면 끝나지 않는 계열이다. 첫 회차가 몇 년 전이어도 이번 주에 회차가 있다. */
    @Test
    void keepsAnEndlessSeriesWhoseFirstOccurrenceIsYearsBeforeTheRange() {
        Schedule endless = save(series("주간 스탠드업", FROM.minusYears(3), null));

        assertThat(idsOf(schedules.findOverlapping(userId, FROM, TO))).containsExactly(endless.id());
    }

    /** 첫 회차가 {@code to}인 계열은 이 기간에 회차가 하나도 없다. 회차는 첫 회차보다 뒤에만 생긴다. */
    @Test
    void dropsASeriesWhoseFirstOccurrenceIsExactlyAtTo() {
        save(series("다음 칸부터 시작하는 계열", TO, null));

        assertThat(schedules.findOverlapping(userId, FROM, TO)).isEmpty();
    }

    /**
     * 처음 해를 적은 매년 기념일은 등록한 날이 아니라 그 해부터 돈다. 생일을 내년으로 등록하고 태어난
     * 해를 적었는데 올해 달력에 생일이 없었다 — 첫 회차가 {@code to} 뒤라고 잘랐기 때문이다.
     */
    @Test
    void keepsAYearlyAnniversaryWithAFirstYearEvenWhenItWasRegisteredAfterTheRange() {
        Schedule birthday = save(anniversary("생일", TO.plusYears(1), 1997));
        save(anniversary("처음 해를 모르는 기념일", TO.plusYears(1), null));

        assertThat(idsOf(schedules.findOverlapping(userId, FROM, TO)))
                .as("처음 해가 있으면 앞선 해에도 회차가 있을 수 있다")
                .containsExactly(birthday.id());
    }

    /**
     * 같은 시각에 시작하는 일정은 흔하다. 타이브레이커가 없으면 Postgres가 돌려주는 차례가 실행 계획에
     * 따라 달라져, 같은 요청을 두 번 해도 달력의 줄 순서가 뒤바뀐다.
     */
    @Test
    void ordersEventsThatStartAtTheSameInstantById() {
        OffsetDateTime sameInstant = FROM.plusDays(1);
        List<UUID> saved = new ArrayList<>();
        for (int index = 0; index < 5; index++) {
            saved.add(save(timed("동시 시작 " + index, sameInstant, sameInstant.plusHours(1)))
                    .id());
        }

        assertThat(idsOf(schedules.findOverlapping(userId, FROM, TO)))
                .as("시작 시각이 같으면 id 오름차순으로 고정한다")
                .containsExactlyElementsOf(saved.stream().sorted().toList());
    }

    /**
     * <b>겹침은 저장된 순간으로만 판정하고 {@code timezone} 컬럼은 보지 않는다.</b> 서울의 9월 7일
     * 종일 일정은 UTC로 9월 6일 15:00에 시작해 9월 7일 15:00에 끝나므로, UTC 기준으로 보면 <b>이틀에
     * 걸친다</b> — "UTC 9월 6일" 질의에도 "UTC 9월 7일" 질의에도 걸린다. 클라이언트가 자기 시간대의
     * 하루를 순간 범위로 바꿔서 보내야 하는 이유가 이것이다. 서버는 시간대를 추론하지 않는다.
     */
    @Test
    void decidesOverlapByTheStoredInstantAndNotByTheLocalCalendarDay() {
        Schedule seoulDay = save(allDayIn("서울 종일", OffsetDateTime.parse("2026-09-07T00:00:00+09:00"), "Asia/Seoul"));
        Schedule utcDay = save(allDayIn("UTC 종일", OffsetDateTime.parse("2026-09-07T00:00:00Z"), "UTC"));

        assertThat(idsOf(schedules.findOverlapping(userId, FROM.minusDays(1), FROM)))
                .as("서울 자정은 UTC로 전날 15:00이라 전날 칸에 이미 걸려 있다")
                .containsExactly(seoulDay.id());
        assertThat(idsOf(schedules.findOverlapping(userId, FROM, TO)))
                .as("같은 종일 일정이 UTC 기준으로는 이틀에 걸친다")
                .containsExactly(seoulDay.id(), utcDay.id());
    }

    /** 같은 순간을 서로 다른 시간대로 적어 둔 두 일정은 함께 걸리고, 적어 둔 시간대는 그대로 되읽힌다. */
    @Test
    void keepsSchedulesThatShareAnInstantAcrossDifferentTimezones() {
        OffsetDateTime instant = FROM.plusHours(9);
        Schedule seoul = save(timedIn("서울 회의", instant, "Asia/Seoul"));
        Schedule newYork = save(timedIn("뉴욕 회의", instant, "America/New_York"));

        List<Schedule> found = schedules.findOverlapping(userId, FROM, TO);

        assertThat(idsOf(found)).containsExactlyInAnyOrder(seoul.id(), newYork.id());
        assertThat(found.stream().map(schedule -> schedule.timezone().getId()).sorted())
                .as("시간대는 표시용으로 그대로 남는다")
                .containsExactly("America/New_York", "Asia/Seoul");
    }

    /**
     * {@code endAt < startAt}인 행은 도메인이 막지만({@code InvalidScheduleTimeRangeException}) 이미
     * 저장된 데이터에는 있을 수 있다. 그런 행이 <b>보이지 않게 되면 사용자가 고칠 수도 없다</b> —
     * 겹침 판정이 시작 시각도 함께 보므로 최소한 시작한 칸에서는 잡혀야 한다.
     */
    @Test
    void keepsARowWhoseEndAtPrecedesItsStartAtSoBadDataStaysVisible() {
        UUID brokenId = insertRawSchedule("뒤집힌 일정", FROM.plusDays(1), FROM.minusDays(1));

        assertThat(idsOf(schedules.findOverlapping(userId, FROM, TO))).containsExactly(brokenId);
    }

    /**
     * 목록의 기준은 시작 시각이 아니라 "아직 끝나지 않았는가"다. 앵커 정각에 끝난 일정은 이미 끝난
     * 일정이고 1마이크로초 뒤에 끝나는 일정은 진행 중이다. 이 한 점을 놓치면 방금 끝난 회의가 목록
     * 맨 위에 계속 남는다.
     */
    @Test
    void dropsAnEventThatEndsExactlyAtTheAnchorAndKeepsOneEndingAMicrosecondLater() {
        save(timed("방금 끝난 회의", FROM.minusHours(1), FROM));
        Schedule running = save(timed("진행 중인 회의", FROM.minusHours(1), FROM.plusNanos(ONE_MICROSECOND_IN_NANOS)));

        assertThat(idsOf(schedules.findFromAnchor(userId, FROM, 20).content()))
                .as("끝난 일정과 진행 중인 일정을 한 점에서 가른다")
                .containsExactly(running.id());
    }

    /**
     * <b>끝 시각이 없는 종일 일정이 앵커 정각에 시작하는 경우다.</b> 목록 조건은
     * {@code COALESCE(endAt, startAt) > anchor} 하나뿐이라, {@code COALESCE}가 빈 끝을 시작으로 메우는
     * 순간 이 일정은 "앵커에 끝난 일정"과 구별되지 않아 사라진다. 클라이언트가 그 날 00:00을 기준으로
     * 목록을 달라고 하면 <b>그 날의 종일 일정이 하나도 오지 않는다.</b>
     *
     * <p>같은 실수를 대상 찾기에서 한 번 고쳤다 — {@code MATCHES_TARGET_REFERENCE}는 겹침 옆에
     * {@code startAt >= :from}을 따로 두어 이 경우를 살리고, {@code findOverlapping}도 그렇다. 검색의
     * {@code UPCOMING} 역시 {@code >= :anchor}라 살아남는다. 목록만 못 보는 것은 <b>같은 질문에 답하는
     * 네 쿼리 사이의 불일치</b>다.
     */
    @Test
    void keepsAnAllDayScheduleWithNoEndAtThatStartsExactlyAtTheAnchor() {
        Schedule allDay = save(allDayWithoutEnd("엄마 생신", FROM));

        List<UUID> searched = schedules
                .search(userId, new ScheduleSearchCriteria(null, null, SchedulePeriod.UPCOMING), FROM, 20)
                .content()
                .stream()
                .map(Schedule::id)
                .toList();

        assertThat(searched).as("검색은 그 날의 종일 일정을 다가오는 일정으로 본다").containsExactly(allDay.id());
        assertThat(idsOf(schedules.findOverlapping(userId, FROM, TO)))
                .as("달력의 기간 조회도 그 일정을 본다")
                .containsExactly(allDay.id());
        assertThat(idsOf(schedules.findFromAnchor(userId, FROM, 20).content()))
                .as("목록도 같은 일정을 봐야 한다")
                .containsExactly(allDay.id());
    }

    @Test
    void neverReturnsAnotherUsersSchedulesFromEitherRangeQuery() {
        UUID otherUserId = insertUser();
        Schedule mine = save(timed("내 회의", FROM.plusDays(1), FROM.plusDays(1).plusHours(1)));
        schedules.save(Schedule.create(
                otherUserId, timed("남의 회의", FROM.plusDays(1), FROM.plusDays(1).plusHours(1))));

        assertThat(idsOf(schedules.findOverlapping(userId, FROM, TO))).containsExactly(mine.id());
        assertThat(idsOf(schedules.findFromAnchor(userId, FROM, 20).content())).containsExactly(mine.id());
    }

    private static List<UUID> idsOf(List<Schedule> found) {
        return found.stream().map(Schedule::id).toList();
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

    /**
     * 도메인이 막는 모양의 행을 넣으려면 어댑터를 지나칠 수밖에 없다. 이미 쌓여 있는 데이터를 흉내내는 자리다.
     *
     * <p><b>제목은 진짜 봉투로 넣는다.</b> 아무 바이트나 넣으면 읽을 때 컨버터가 걸러 낸다 — 그것이
     * 맞는 동작이고, 여기서 확인하려는 것은 그 앞의 날짜 계산이다.
     */
    private UUID insertRawSchedule(String title, OffsetDateTime startAt, OffsetDateTime endAt) {
        UUID id = UUID.randomUUID();
        entityManager
                .createNativeQuery(
                        """
                        INSERT INTO schedules (id, user_id, title_enc, start_at, end_at, timezone, status)
                        VALUES (:id, :userId, :title, :startAt, :endAt, :timezone, 'ACTIVE')
                        """)
                .setParameter("id", id)
                .setParameter("title", cipher.seal(title))
                .setParameter("userId", userId)
                .setParameter("startAt", startAt)
                .setParameter("endAt", endAt)
                .setParameter("timezone", "UTC")
                .executeUpdate();
        return id;
    }

    private static NewSchedule timed(String title, OffsetDateTime startAt, OffsetDateTime endAt) {
        return new NewSchedule(
                title, null, startAt, endAt, false, "UTC", null, null, null, List.of(), ScheduleRecurrence.NONE, null);
    }

    private static NewSchedule timedIn(String title, OffsetDateTime startAt, String timezone) {
        return new NewSchedule(
                title,
                null,
                startAt,
                startAt.plusHours(1),
                false,
                timezone,
                null,
                null,
                null,
                List.of(),
                ScheduleRecurrence.NONE,
                null);
    }

    /** 끝 시각이 없는 종일 일정. 종일이면 {@code endAt}이 필수가 아니라 실제로 비어서 저장된다. */
    private static NewSchedule allDayWithoutEnd(String title, OffsetDateTime startAt) {
        return new NewSchedule(
                title, null, startAt, null, true, "UTC", null, null, null, List.of(), ScheduleRecurrence.NONE, null);
    }

    private static NewSchedule allDayIn(String title, OffsetDateTime startAt, String timezone) {
        return new NewSchedule(
                title,
                null,
                startAt,
                startAt.plusDays(1),
                true,
                timezone,
                null,
                null,
                null,
                List.of(),
                ScheduleRecurrence.NONE,
                null);
    }

    private static NewSchedule anniversary(String title, OffsetDateTime startAt, Integer sinceYear) {
        return new NewSchedule(
                title,
                null,
                startAt,
                null,
                true,
                "UTC",
                null,
                null,
                null,
                List.of(),
                ScheduleRecurrence.YEARLY,
                null,
                null,
                List.of(),
                sinceYear,
                List.of());
    }

    private static NewSchedule series(String title, OffsetDateTime startAt, OffsetDateTime recurrenceEndAt) {
        return new NewSchedule(
                title,
                null,
                startAt,
                startAt.plusHours(1),
                false,
                "UTC",
                null,
                null,
                null,
                List.of(),
                ScheduleRecurrence.WEEKLY,
                recurrenceEndAt);
    }
}
