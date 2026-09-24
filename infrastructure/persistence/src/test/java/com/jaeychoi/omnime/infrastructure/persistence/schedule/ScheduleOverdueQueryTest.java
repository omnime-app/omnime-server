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
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 밀린 일의 기간 경계는 SQL의 비교 연산으로만 정해진다. 인메모리 구현이 맞아도 쿼리가 {@code >}로 적혀 있으면 경계 날의
 * 일정이 빠진다 — 실제 Postgres에 건다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class ScheduleOverdueQueryTest {

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    private static final OffsetDateTime AS_OF = OffsetDateTime.parse("2026-09-25T00:00:00+09:00");
    private static final OffsetDateTime SINCE = AS_OF.minusDays(90);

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
    private UUID todoCategory;

    @BeforeEach
    void setUp() {
        schedules = new JpaScheduleRepository(
                scheduleJpaRepository, reminderJpaRepository, new TransactionTemplate(transactionManager));
        userId = insertUser();
        todoCategory = insertCategory();
    }

    @Test
    void keepsTheBoundaryDayAndDropsWhatIsOlder() {
        Schedule edge = save("경계", SINCE);
        Schedule recent = save("최근", AS_OF.minusHours(1));
        save("너무 오래됨", SINCE.minusSeconds(1));
        save("오늘 마감", AS_OF);

        List<Schedule> found = schedules.findOverdue(userId, Set.of(todoCategory), SINCE, AS_OF, 100);

        assertThat(found).extracting(Schedule::id).containsExactly(recent.id(), edge.id());
        assertThat(schedules.countOverdue(userId, Set.of(todoCategory), SINCE, AS_OF))
                .isEqualTo(2);
    }

    /** 마감은 끝이 있으면 끝이다. 기간 전에 시작해 기간 안에서 끝난 일은 든다. */
    @Test
    void measuresTheDeadlineByTheEnd() {
        Schedule longTask = save("긴 일", SINCE.minusDays(10), SINCE.plusDays(1));

        List<Schedule> found = schedules.findOverdue(userId, Set.of(todoCategory), SINCE, AS_OF, 100);

        assertThat(found).extracting(Schedule::id).containsExactly(longTask.id());
    }

    private Schedule save(String title, OffsetDateTime deadline) {
        return save(title, deadline, deadline);
    }

    private Schedule save(String title, OffsetDateTime startAt, OffsetDateTime endAt) {
        return schedules.save(Schedule.create(
                userId,
                new NewSchedule(
                        title,
                        null,
                        startAt,
                        endAt,
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        todoCategory,
                        List.of(),
                        ScheduleRecurrence.NONE,
                        null)));
    }

    private UUID insertUser() {
        UUID id = UUID.randomUUID();
        entityManager
                .createNativeQuery("INSERT INTO users (id, nickname, timezone) VALUES (:id, :nickname, :timezone)")
                .setParameter("id", id)
                .setParameter("nickname", "밀린일-" + id)
                .setParameter("timezone", "Asia/Seoul")
                .executeUpdate();
        return id;
    }

    private UUID insertCategory() {
        UUID id = UUID.randomUUID();
        entityManager
                .createNativeQuery(
                        """
                        INSERT INTO schedule_categories (id, user_id, name, color, sort_order, type)
                        VALUES (:id, :userId, '할 일', '#6366F2', 0, 'TODO')
                        """)
                .setParameter("id", id)
                .setParameter("userId", userId)
                .executeUpdate();
        return id;
    }
}
