package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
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

import com.jaeychoi.omnime.domain.schedule.course.CourseStop;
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
                Runnable::run,
                (user, id) -> {},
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
    void deletingTheScheduleTakesTheCourseWithIt() {
        Schedule trip = schedules.save(trip());
        stops.add(trip.id(), List.of(stop(DAY1, null, "편의점", OffsetDateTime.now())));

        schedules.deleteById(trip.id());

        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM schedule_course_stops WHERE schedule_id = ?", Integer.class, trip.id()))
                .isZero();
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
