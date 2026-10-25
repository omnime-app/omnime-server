package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManagerFactory;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleTextChanges;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 묶음 만들기({@link JpaScheduleRepository#insertAll})를 실제 Postgres에 건다 — 일정 행이 정말 JDBC 묶음 하나로 나가는지, 알림이
 * 함께 들어가는지, 부르는 쪽 트랜잭션과 한 몸인지, 짝 하나가 부딪히면 전부 되돌아가는지.
 */
@DataJpaTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class ScheduleBatchInsertsTest {

    private static final String APPLE = "apple_local";
    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-09-28T15:00:00+09:00");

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
    private EntityManagerFactory entityManagerFactory;

    @Autowired
    private JdbcTemplate jdbc;

    private final List<Collection<UUID>> announced = new ArrayList<>();
    private TransactionTemplate transactions;
    private JpaScheduleRepository schedules;
    private UUID owner;

    @BeforeEach
    void setUp() {
        transactions = new TransactionTemplate(transactionManager);
        // 옛 짝 칸은 아무 제공자 키나 받았지만 이음 표는 제공자 목록에 있는 것만 받는다. "다른 캘린더"를 목록에 둔다.
        jdbc.update(
                """
                INSERT INTO integration_providers (provider_key, display_name, kind, available, sort_order)
                VALUES ('google_calendar', '구글 캘린더', 'CALENDAR', TRUE, 30)
                ON CONFLICT (provider_key) DO NOTHING
                """);
        schedules = new JpaScheduleRepository(
                scheduleJpaRepository, reminderJpaRepository, transactions, Runnable::run, new ScheduleTextChanges() {
                    @Override
                    public void changed(UUID userId, UUID scheduleId) {
                        announced.add(List.of(scheduleId));
                    }

                    @Override
                    public void changedAll(UUID userId, Collection<UUID> scheduleIds) {
                        announced.add(List.copyOf(scheduleIds));
                    }
                });
        owner = user();
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM users WHERE id = ?", owner);
    }

    /** 한 건 저장은 행마다 문장을 새로 준비한다. 묶음이면 일정 다섯 개가 준비된 문장 하나로 나간다. */
    @Test
    void insertsTheSchedulesAsOneJdbcBatchWithTheirReminders() {
        List<Schedule> batch = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            batch.add(Schedule.create(owner, paired("EK-" + i, List.of(10, 30))));
        }
        Statistics statistics =
                entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();

        List<Schedule> saved = schedules.insertAll(batch);

        assertThat(statistics.getPrepareStatementCount()).isOne();
        assertThat(saved).extracting(Schedule::id).containsExactlyElementsOf(ids(batch));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM schedules WHERE user_id = ?", Integer.class, owner))
                .isEqualTo(5);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM schedule_reminders r JOIN schedules s ON s.id = r.schedule_id"
                                + " WHERE s.user_id = ?",
                        Integer.class,
                        owner))
                .isEqualTo(10);
        assertThat(schedules
                        .findByIdAndUserId(batch.getFirst().id(), owner)
                        .orElseThrow()
                        .reminderMinutesBeforeList())
                .containsExactlyInAnyOrder(10, 30);
        assertThat(announced).as("의미 벡터는 한 번에 알린다").containsExactly(ids(batch));
    }

    /** 수정 기록의 "만들었다"가 같은 트랜잭션에 들어갈 수 있는 것은 부르는 쪽 트랜잭션에 합류하기 때문이다. */
    @Test
    void joinsTheCallersTransaction() {
        transactions.executeWithoutResult(status -> {
            schedules.insertAll(List.of(Schedule.create(owner, paired("EK-1", List.of(10)))));
            status.setRollbackOnly();
        });

        assertThat(jdbc.queryForObject("SELECT count(*) FROM schedules WHERE user_id = ?", Integer.class, owner))
                .isZero();
    }

    /** 걸러 냈어야 할 짝이 끼면 DB가 막고, 묶음 전부가 되돌아간다 — 반쯤 들어간 묶음은 없다. */
    @Test
    void rollsBackTheWholeBatchWhenOnePairIsAlreadyTaken() {
        schedules.save(Schedule.create(owner, paired("EK-1", List.of())));

        assertThatThrownBy(() -> schedules.insertAll(List.of(
                        Schedule.create(owner, paired("EK-2", List.of(10))),
                        Schedule.create(owner, paired("EK-1", List.of())))))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM schedules WHERE user_id = ?", Integer.class, owner))
                .isOne();
    }

    @Test
    void findsPairedSchedulesOfTheSameProviderAndEventInOneQuery() {
        Schedule apple = schedules.save(Schedule.create(owner, paired("EK-1", List.of(10))));
        schedules.save(Schedule.create(owner, pairedWith("google_calendar", "EK-2", List.of())));

        List<Schedule> found = schedules.findAllByExternalCalendar(
                owner,
                List.of(
                        new ExternalCalendarLink(APPLE, "EK-1"),
                        new ExternalCalendarLink(APPLE, "EK-2"),
                        new ExternalCalendarLink(APPLE, "EK-3")));

        assertThat(found).singleElement().satisfies(schedule -> {
            assertThat(schedule.id()).isEqualTo(apple.id());
            assertThat(schedule.reminderMinutesBeforeList()).containsExactly(10);
        });
    }

    private static List<UUID> ids(List<Schedule> schedules) {
        return schedules.stream().map(Schedule::id).toList();
    }

    private static NewSchedule paired(String eventId, List<Integer> reminders) {
        return pairedWith(APPLE, eventId, reminders);
    }

    private static NewSchedule pairedWith(String provider, String eventId, List<Integer> reminders) {
        return new NewSchedule(
                "병원",
                "메모",
                START_AT,
                START_AT.plusHours(1),
                false,
                "Asia/Seoul",
                null,
                null,
                null,
                reminders,
                ScheduleRecurrence.NONE,
                null,
                new ExternalCalendarLink(provider, eventId));
    }

    private UUID user() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", id, "사용자-" + id);
        return id;
    }
}
