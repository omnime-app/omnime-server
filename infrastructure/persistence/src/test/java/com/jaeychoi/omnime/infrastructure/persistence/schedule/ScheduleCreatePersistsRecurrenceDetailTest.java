package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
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
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * <b>만들 때 적은 반복의 세부가 그대로 남는다.</b> 새 행은 고칠 때와 다른 길({@code ScheduleEntity.from})로
 * 들어가는데, 그 길이 매주 요일·기념일의 처음 해·며칠째 회차를 옮기지 않아 만들자마자 사라졌다.
 * 한 번 고친 뒤에야 살아나서, 기념일을 만들며 태어난 해를 적은 사람은 지난 생일을 찾지 못했다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class ScheduleCreatePersistsRecurrenceDetailTest {

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    private static final OffsetDateTime START = OffsetDateTime.parse("2027-02-09T00:00:00Z");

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
    void keepsTheFirstYearOfAYearlyAnniversary() {
        Schedule saved =
                schedules.save(Schedule.create(userId, input(ScheduleRecurrence.YEARLY, List.of(), 1997, List.of())));

        assertThat(reread(saved).anniversarySinceYear()).isEqualTo(1997);
    }

    @Test
    void keepsTheMilestonesOfACountingAnniversary() {
        Schedule saved = schedules.save(
                Schedule.create(userId, input(ScheduleRecurrence.NONE, List.of(), null, List.of(100, 1000))));

        assertThat(reread(saved).milestoneDays()).containsExactly(100, 1000);
    }

    @Test
    void keepsTheWeekdaysOfAWeeklySeries() {
        Schedule saved = schedules.save(
                Schedule.create(userId, input(ScheduleRecurrence.WEEKLY, List.of(1, 3), null, List.of())));

        assertThat(reread(saved).recurrenceWeekdays()).containsExactly(1, 3);
    }

    /** 영속성 컨텍스트를 비워 DB에 실제로 적힌 것을 읽는다. 저장이 돌려준 객체는 입력을 그대로 비출 수 있다. */
    private Schedule reread(Schedule saved) {
        entityManager.flush();
        entityManager.clear();
        return schedules.findByIdAndUserId(saved.id(), userId).orElseThrow();
    }

    private static NewSchedule input(
            ScheduleRecurrence recurrence, List<Integer> weekdays, Integer sinceYear, List<Integer> milestones) {
        return new NewSchedule(
                "기념일",
                null,
                START,
                null,
                true,
                "UTC",
                null,
                null,
                null,
                List.of(),
                recurrence,
                null,
                null,
                weekdays,
                sinceYear,
                milestones);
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
}
