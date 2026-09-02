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
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleCursor;
import com.jaeychoi.omnime.domain.schedule.model.SchedulePeriod;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSearchCriteria;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.PostgresImage;
import com.jaeychoi.omnime.support.common.CursorPage;

/**
 * 커서 페이징의 경계. 무한 스크롤이 어긋나는 자리는 언제나 <b>페이지와 페이지가 맞닿는 한 줄</b>이고,
 * 그 한 줄은 조건이 {@code (startAt, id)} 튜플로 비교될 때만 정확히 한 번 나온다. {@code startAt}만
 * 보면 같은 시각에 시작하는 일정이 경계에 걸렸을 때 <b>시각 단위로 건너뛰어</b> 나머지가 통째로
 * 사라지고, 등호를 품으면 같은 줄이 두 번 온다.
 *
 * <p>인메모리 구현은 자바 비교자로 같은 정렬을 흉내낼 뿐이라 이 계약을 증명하지 못한다 — 실제로
 * 어긋나는 것은 Postgres가 만드는 정렬과 커서 비교식이므로 진짜 데이터베이스에 건다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class ScheduleCursorPagingBoundaryTest {

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(PostgresImage.NAME);

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.flyway.enabled", () -> true);
        registry.add("spring.flyway.locations", MigrationLocations::property);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    private static final OffsetDateTime ANCHOR = OffsetDateTime.parse("2026-09-07T00:00:00Z");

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
     * 다음 페이지가 있는지는 {@code limit + 1}건을 읽어 판정한다. 남은 행이 정확히 {@code limit}일 때
     * 다음이 있다고 말하면 클라이언트가 <b>빈 페이지를 한 번 더</b> 받고, 반대로 말하면 마지막 한 줄이
     * 사라진다.
     */
    @Test
    void reportsNoNextPageWhenTheRowsExactlyFillTheLimit() {
        saveDaily(3);

        CursorPage<Schedule> exactFit = schedules.findFromAnchor(userId, ANCHOR, 3);
        CursorPage<Schedule> oneShort = schedules.findFromAnchor(userId, ANCHOR, 2);

        assertThat(exactFit.content()).hasSize(3);
        assertThat(exactFit.hasNext()).as("딱 맞게 채운 페이지 뒤에는 아무것도 없다").isFalse();
        assertThat(exactFit.nextCursor()).isNull();
        assertThat(oneShort.content()).hasSize(2);
        assertThat(oneShort.hasNext()).isTrue();
        assertThat(oneShort.nextCursor()).isNotNull();
    }

    /** {@code limit}의 하한은 1이다. 한 줄만 달라고 해도 두 줄을 읽어 판정해야 다음이 있는지를 안다. */
    @Test
    void returnsExactlyOneRowAndACursorWhenTheLimitIsOne() {
        saveDaily(2);

        CursorPage<Schedule> page = schedules.findFromAnchor(userId, ANCHOR, 1);

        assertThat(page.content()).hasSize(1);
        assertThat(page.hasNext()).isTrue();
        assertThat(page.nextCursor()).isNotNull();
    }

    /**
     * 같은 시각에 시작하는 일정만 모아 한 줄씩 넘긴다. 커서가 {@code startAt}만 비교하면 두 번째
     * 페이지에서 <b>같은 시각의 나머지가 통째로 건너뛰어진다</b> — 한 줄씩 넘기는 것이 그 경계를 매
     * 행마다 밟는 가장 가혹한 방법이다.
     */
    @Test
    void walksEveryScheduleExactlyOnceWhenTheyAllStartAtTheSameInstant() {
        OffsetDateTime sameInstant = ANCHOR.plusDays(1);
        List<UUID> saved = new ArrayList<>();
        for (int index = 0; index < 5; index++) {
            saved.add(save(timed("동시 시작 " + index, sameInstant, sameInstant.plusHours(1)))
                    .id());
        }

        assertThat(walkPages(1))
                .as("한 줄씩 넘겨도 중복도 누락도 없다")
                .containsExactlyElementsOf(saved.stream().sorted().toList());
    }

    /** 같은 시각과 다른 시각이 섞이면 커서가 두 비교식 사이를 오간다. 그 전환점에서 줄이 새는지 본다. */
    @Test
    void walksAMixOfSharedAndDistinctStartTimesWithoutDuplicatesOrGaps() {
        for (int day = 1; day <= 3; day++) {
            OffsetDateTime startAt = ANCHOR.plusDays(day);
            save(timed("아침 " + day, startAt, startAt.plusHours(1)));
            save(timed("같은 시각 " + day, startAt, startAt.plusHours(2)));
            save(timed("저녁 " + day, startAt.plusHours(9), startAt.plusHours(10)));
        }

        List<UUID> onePage = idsOf(schedules.findFromAnchor(userId, ANCHOR, 100).content());

        assertThat(onePage).hasSize(9);
        assertThat(walkPages(2)).as("두 줄씩 넘긴 결과가 한 번에 읽은 결과와 같다").containsExactlyElementsOf(onePage);
        assertThat(walkPages(4)).containsExactlyElementsOf(onePage);
    }

    /**
     * 마지막 행을 가리키는 커서로 한 번 더 물으면 빈 페이지가 와야 한다. 커서 비교가 등호를 품으면 그
     * 마지막 행이 다음 페이지에 <b>한 번 더</b> 실려 무한 스크롤이 같은 줄을 반복한다.
     */
    @Test
    void returnsAnEmptyPageWhenTheCursorPointsAtTheLastRow() {
        save(timed("첫 회의", ANCHOR.plusDays(1), ANCHOR.plusDays(1).plusHours(1)));
        Schedule last =
                save(timed("마지막 회의", ANCHOR.plusDays(2), ANCHOR.plusDays(2).plusHours(1)));

        CursorPage<Schedule> beyond =
                schedules.findAfterCursor(userId, new ScheduleCursor(ANCHOR, last.startAt(), last.id()), 20);

        assertThat(beyond.content()).isEmpty();
        assertThat(beyond.hasNext()).isFalse();
        assertThat(beyond.nextCursor()).isNull();
    }

    /** 일정이 하나도 없는 첫 페이지는 빈 목록이지 예외가 아니다. 가입 직후의 첫 화면이 이 경우다. */
    @Test
    void returnsAnEmptyFirstPageWhenTheUserHasNothing() {
        CursorPage<Schedule> page = schedules.findFromAnchor(userId, ANCHOR, 20);

        assertThat(page.content()).isEmpty();
        assertThat(page.hasNext()).isFalse();
        assertThat(page.nextCursor()).isNull();
        assertThat(page.totalElements()).as("목록 조회는 총 개수를 세지 않는다").isEmpty();
    }

    /**
     * <b>앵커는 커서에 실려 다음 페이지에도 그대로 적용된다.</b> 다음 페이지에서 앵커를 다시 계산하면,
     * 첫 페이지를 그린 뒤 이미 끝나 버린 일정이 뒤늦게 끼어들거나 반대로 사라진다. 첫 페이지 기준을
     * 계속 쓰는지 확인하려면 <b>커서의 앵커를 첫 페이지보다 뒤로</b> 놓고 그 사이에 끝난 일정을 둔다.
     */
    @Test
    void usesTheAnchorCarriedInTheCursorSoSchedulesThatFinishedBeforeItNeverJoinALaterPage() {
        Schedule first = save(timed("첫 회의", ANCHOR.plusHours(1), ANCHOR.plusHours(2)));
        save(timed("커서 앵커 전에 끝난 회의", ANCHOR.plusHours(2), ANCHOR.plusHours(3)));
        Schedule stillRunning = save(timed("아직 안 끝난 회의", ANCHOR.plusHours(3), ANCHOR.plusHours(5)));

        OffsetDateTime laterAnchor = ANCHOR.plusHours(4);
        CursorPage<Schedule> page =
                schedules.findAfterCursor(userId, new ScheduleCursor(laterAnchor, first.startAt(), first.id()), 20);

        assertThat(idsOf(page.content())).as("커서에 실린 앵커가 판정한다").containsExactly(stillRunning.id());
    }

    @Test
    void neverLeaksAnotherUsersScheduleWhileWalkingPages() {
        UUID otherUserId = insertUser();
        OffsetDateTime sameInstant = ANCHOR.plusDays(1);
        List<UUID> mine = new ArrayList<>();
        for (int index = 0; index < 3; index++) {
            mine.add(save(timed("내 회의 " + index, sameInstant, sameInstant.plusHours(1)))
                    .id());
            schedules.save(
                    Schedule.create(otherUserId, timed("남의 회의 " + index, sameInstant, sameInstant.plusHours(1))));
        }

        assertThat(walkPages(1))
                .as("한 줄씩 넘겨도 남의 일정이 끼어들지 않는다")
                .containsExactlyElementsOf(mine.stream().sorted().toList());
    }

    /**
     * 검색은 정렬이 뒤집혀 있어 커서 비교도 뒤집혀야 한다. 방향이 어긋나면 두 번째 페이지가 첫
     * 페이지를 다시 준다 — 같은 시각으로 몰아 두면 그 어긋남이 첫 경계에서 바로 드러난다.
     */
    @Test
    void walksSearchResultsDescendingThroughIdenticalStartTimesOneRowAtATime() {
        OffsetDateTime sameInstant = ANCHOR.minusDays(1);
        for (int index = 0; index < 5; index++) {
            save(timed("검색 대상 " + index, sameInstant, sameInstant.plusHours(1)));
        }

        List<UUID> onePage = idsOf(search(2000).content());

        assertThat(onePage).hasSize(5);
        assertThat(walkSearchPages(1)).as("내림차순도 한 줄씩 정확히 한 번씩").containsExactlyElementsOf(onePage);
    }

    /** 검색의 마지막 줄을 가리키는 커서도 빈 페이지를 준다. 총 개수는 첫 페이지에서만 센다. */
    @Test
    void returnsAnEmptySearchPageWhenTheCursorPointsAtTheLastRow() {
        Schedule oldest =
                save(timed("검색 대상 1", ANCHOR.minusDays(2), ANCHOR.minusDays(2).plusHours(1)));
        save(timed("검색 대상 2", ANCHOR.minusDays(1), ANCHOR.minusDays(1).plusHours(1)));

        CursorPage<Schedule> beyond = schedules.searchAfterCursor(
                userId,
                new ScheduleSearchCriteria("검색 대상", null, SchedulePeriod.ALL),
                new ScheduleCursor(ANCHOR, oldest.startAt(), oldest.id()),
                20);

        assertThat(beyond.content()).as("내림차순의 마지막은 가장 오래된 줄이다").isEmpty();
        assertThat(beyond.hasNext()).isFalse();
        assertThat(beyond.totalElements()).isEmpty();
    }

    /** 아무것도 걸리지 않은 검색은 0을 센다. 비어 있는 것과 세지 않은 것은 다르다. */
    @Test
    void countsZeroAndReportsNoNextPageWhenNothingMatchesTheSearch() {
        save(timed("팀 회의", ANCHOR.plusDays(1), ANCHOR.plusDays(1).plusHours(1)));

        CursorPage<Schedule> page = schedules.search(
                userId, new ScheduleSearchCriteria("있을 리 없는 검색어", null, SchedulePeriod.ALL), ANCHOR, 20);

        assertThat(page.content()).isEmpty();
        assertThat(page.hasNext()).isFalse();
        assertThat(page.nextCursor()).isNull();
        assertThat(page.totalElements()).contains(0L);
    }

    private CursorPage<Schedule> search(int limit) {
        return schedules.search(userId, new ScheduleSearchCriteria("검색 대상", null, SchedulePeriod.ALL), ANCHOR, limit);
    }

    private List<UUID> walkPages(int limit) {
        List<UUID> collected = new ArrayList<>();
        CursorPage<Schedule> page = schedules.findFromAnchor(userId, ANCHOR, limit);
        while (true) {
            page.content().forEach(schedule -> collected.add(schedule.id()));
            if (!page.hasNext()) {
                return collected;
            }
            page = schedules.findAfterCursor(userId, ScheduleCursor.decode(page.nextCursor()), limit);
        }
    }

    private List<UUID> walkSearchPages(int limit) {
        List<UUID> collected = new ArrayList<>();
        CursorPage<Schedule> page = search(limit);
        while (true) {
            page.content().forEach(schedule -> collected.add(schedule.id()));
            if (!page.hasNext()) {
                return collected;
            }
            page = schedules.searchAfterCursor(
                    userId,
                    new ScheduleSearchCriteria("검색 대상", null, SchedulePeriod.ALL),
                    ScheduleCursor.decode(page.nextCursor()),
                    limit);
        }
    }

    private void saveDaily(int count) {
        for (int day = 1; day <= count; day++) {
            save(timed("회의 " + day, ANCHOR.plusDays(day), ANCHOR.plusDays(day).plusHours(1)));
        }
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

    private static NewSchedule timed(String title, OffsetDateTime startAt, OffsetDateTime endAt) {
        return new NewSchedule(
                title, null, startAt, endAt, false, "UTC", null, null, null, List.of(), ScheduleRecurrence.NONE, null);
    }
}
