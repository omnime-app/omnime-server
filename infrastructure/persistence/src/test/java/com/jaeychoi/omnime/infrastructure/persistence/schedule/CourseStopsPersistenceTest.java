package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.schedule.course.CourseRevision;
import com.jaeychoi.omnime.domain.schedule.course.CourseStop;
import com.jaeychoi.omnime.domain.schedule.course.CourseStopDraft;
import com.jaeychoi.omnime.domain.schedule.course.CourseStopLimits;
import com.jaeychoi.omnime.domain.schedule.course.CourseStops;
import com.jaeychoi.omnime.domain.schedule.course.ReviseCourse;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletedVia;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletion;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 여정의 코스를 실제 Postgres에 건다 — 차례(시간 미정은 그날 뒤), 글이 잠겨 들어가는지, 여정을 통째로 옮기면 코스도 같은
 * 트랜잭션에서 옮겨지는지, 일정을 지우면 함께 사라지는지.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class CourseStopsPersistenceTest {

    private static final LocalDate DAY1 = LocalDate.of(2026, 10, 3);
    private static final LocalDate DAY2 = LocalDate.of(2026, 10, 4);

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
    private ScheduleOccurrenceOverrideJpaRepository overrideJpaRepository;

    @Autowired
    private ScheduleStepJpaRepository stepJpaRepository;

    @Autowired
    private ScheduleStepCheckJpaRepository stepCheckJpaRepository;

    @Autowired
    private CourseStopJpaRepository courseStopJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;

    private JpaScheduleRepository schedules;
    private JpaCourseStops stops;
    private UUID userId;

    @BeforeEach
    void setUp() {
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);
        stops = new JpaCourseStops(courseStopJpaRepository, transactions);
        schedules = new JpaScheduleRepository(
                scheduleJpaRepository,
                reminderJpaRepository,
                transactions,
                SchedulePersistenceConfiguration.seriesFollowers(
                        new JpaScheduleOccurrenceOverrides(
                                overrideJpaRepository, scheduleJpaRepository, reminderJpaRepository, transactions),
                        new JpaScheduleStepChecks(stepCheckJpaRepository, stepJpaRepository, scheduleJpaRepository),
                        stops));
        userId = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", userId, "재영-" + userId);
    }

    @Test
    void stopsComeBackByDayThenTimeWithUntimedLast() {
        Schedule trip = schedules.save(trip());
        OffsetDateTime written = OffsetDateTime.parse("2026-09-27T00:00:00Z");
        stops.add(
                trip.id(),
                List.of(
                        stop(DAY2, LocalTime.of(9, 0), "성산일출봉", written),
                        stop(DAY1, null, "편의점", written),
                        stop(DAY1, LocalTime.of(11, 0), "새별오름", written.plusNanos(1_000)),
                        stop(DAY1, null, "주유소", written.plusNanos(2_000))));

        assertThat(stops.of(trip.id())).extracting(CourseStop::title).containsExactly("새별오름", "편의점", "주유소", "성산일출봉");
        assertThat(stops.of(List.of(trip.id())).get(trip.id())).hasSize(4);
    }

    /** 이름·장소·메모는 잠가 둔다 — 표에 평문이 없다. */
    @Test
    void theTextIsSealed() {
        Schedule trip = schedules.save(trip());
        stops.add(
                trip.id(),
                List.of(new CourseStop(UUID.randomUUID(), DAY1, null, "협재해변", "한림읍", "노을", OffsetDateTime.now())));

        byte[] sealed = jdbc.queryForObject(
                "SELECT title_enc FROM schedule_course_stops WHERE schedule_id = ?", byte[].class, trip.id());

        assertThat(new String(sealed, StandardCharsets.UTF_8)).doesNotContain("협재해변");
        assertThat(stops.of(trip.id()).getFirst().location()).isEqualTo("한림읍");
    }

    /** 여정을 통째로 하루 뒤로 옮기면 코스도 하루 뒤다. 기간만 늘리면 건드리지 않는다. */
    @Test
    void movingTheWholeTripMovesTheCourseButStretchingDoesNot() {
        Schedule trip = schedules.save(trip());
        stops.add(trip.id(), List.of(stop(DAY1, LocalTime.of(11, 0), "새별오름", OffsetDateTime.now())));

        schedules.update(trip.id(), userId, current -> current.applying(moveTo("2026-10-04", "2026-10-07")));
        assertThat(stops.of(trip.id()).getFirst().day()).isEqualTo(DAY2);

        schedules.update(trip.id(), userId, current -> current.applying(moveTo("2026-10-04", "2026-10-09")));
        assertThat(stops.of(trip.id()).getFirst().day()).isEqualTo(DAY2);
    }

    @Test
    void deletingTheScheduleKeepsTheCourseForARestore() {
        Schedule trip = schedules.save(trip());
        stops.add(trip.id(), List.of(stop(DAY1, null, "편의점", OffsetDateTime.now())));

        schedules.deleteById(trip.id(), ScheduleDeletion.by(userId, ScheduleDeletedVia.APP));

        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM schedule_course_stops WHERE schedule_id = ?", Integer.class, trip.id()))
                .isEqualTo(1);
    }

    /**
     * AI 제안의 코스 고치기는 수락하는 쪽이 한 트랜잭션으로 감싼다. 빼고 바꾼 뒤 더하다가 실패하면 뺀 곳도 바꾼 시각도 되돌아간다 —
     * "카페는 옮겨졌는데 경포대는 안 들어간" 코스가 남지 않는다.
     */
    @Test
    void aCourseRevisionThatFailsHalfwayLeavesTheCourseAsItWas() {
        UUID tripCategory = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO schedule_categories (id, user_id, name, color, sort_order, type)"
                        + " VALUES (?, ?, '여행', '#6366F2', 0, 'ITINERARY')",
                tripCategory,
                userId);
        Schedule trip = schedules.save(Schedule.create(
                        userId,
                        new NewSchedule(
                                "강릉 여행",
                                null,
                                OffsetDateTime.parse("2026-10-03T00:00:00+09:00"),
                                OffsetDateTime.parse("2026-10-05T00:00:00+09:00"),
                                true,
                                "Asia/Seoul",
                                null,
                                null,
                                tripCategory,
                                List.of(),
                                null,
                                null))
                .asItinerary());
        OffsetDateTime written = OffsetDateTime.parse("2026-09-27T00:00:00Z");
        CourseStop cafe = stop(DAY1, LocalTime.of(10, 0), "안목 카페", written);
        CourseStop tofu = stop(DAY2, null, "초당 순두부", written.plusNanos(1_000));
        stops.add(trip.id(), List.of(cafe, tofu));
        CourseStops failingToAdd = new CourseStops() {
            @Override
            public List<CourseStop> of(UUID scheduleId) {
                return stops.of(scheduleId);
            }

            @Override
            public java.util.Map<UUID, List<CourseStop>> of(java.util.Collection<UUID> scheduleIds) {
                return stops.of(scheduleIds);
            }

            @Override
            public int count(UUID scheduleId) {
                return stops.count(scheduleId);
            }

            @Override
            public void add(UUID scheduleId, List<CourseStop> added) {
                throw new IllegalStateException("write failed");
            }

            @Override
            public int replace(UUID scheduleId, CourseStop stop) {
                return stops.replace(scheduleId, stop);
            }

            @Override
            public int delete(UUID scheduleId, UUID stopId) {
                return stops.delete(scheduleId, stopId);
            }

            @Override
            public void shiftDays(UUID scheduleId, long days) {
                stops.shiftDays(scheduleId, days);
            }
        };
        ReviseCourse revise = new ReviseCourse(
                schedules,
                user -> Set.of(tripCategory),
                failingToAdd,
                new CourseStopLimits(100, 40, 100, 200),
                Clock.systemUTC());
        CourseRevision revision = new CourseRevision(
                List.of(new CourseStopDraft(DAY2, LocalTime.of(15, 0), "경포대", null, null)),
                List.of(new CourseRevision.Change(
                        cafe.id(), new CourseStopDraft(DAY1, LocalTime.of(11, 0), "안목 카페", null, null))),
                List.of(tofu.id()));

        assertThatThrownBy(() -> new TransactionTemplate(transactionManager)
                        .executeWithoutResult(status -> revise.revise(userId, trip.id(), revision)))
                .isInstanceOf(IllegalStateException.class);

        assertThat(stops.of(trip.id()))
                .extracting(CourseStop::title, CourseStop::time)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("안목 카페", LocalTime.of(10, 0)),
                        org.assertj.core.groups.Tuple.tuple("초당 순두부", null));
    }

    private static ScheduleUpdate moveTo(String firstDay, String dayAfterLast) {
        return new ScheduleUpdate(
                null,
                null,
                OffsetDateTime.parse(firstDay + "T00:00:00+09:00"),
                OffsetDateTime.parse(dayAfterLast + "T00:00:00+09:00"),
                null,
                null,
                null,
                null,
                null);
    }

    private static CourseStop stop(LocalDate day, LocalTime time, String title, OffsetDateTime createdAt) {
        return new CourseStop(UUID.randomUUID(), day, time, title, null, null, createdAt);
    }

    private Schedule trip() {
        return Schedule.create(
                userId,
                new NewSchedule(
                        "제주 여행",
                        null,
                        OffsetDateTime.parse("2026-10-03T00:00:00+09:00"),
                        OffsetDateTime.parse("2026-10-06T00:00:00+09:00"),
                        true,
                        "Asia/Seoul",
                        null,
                        null,
                        List.of()));
    }
}
