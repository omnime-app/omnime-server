package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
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
import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 데이터베이스가 거절한 쓰기가 <b>어떤 모양으로 웹 계층에 닿는지</b>를 고정한다.
 *
 * <p>{@code ApiExceptionHandler}는 이 실패들을 404와 409로 가르는데, 그 판단의 유일한 근거가 예외 사슬
 * 안의 SQLSTATE다 — 외래 키 위반도 유니크 위반도 Spring을 지나면 {@link DataIntegrityViolationException}
 * 하나로 합쳐져 타입만으로는 갈리지 않는다. 그래서 여기서 진짜 Postgres에 걸어 두 코드가 실제로 실려
 * 오는지 확인한다. 인메모리 대역은 이 계약을 증명하지 못한다.
 *
 * <p>경합을 흉내내지 않고 순서대로 두 번 쓴다. 같은 제약이 같은 코드로 튕기므로 결과는 같고, 스레드를
 * 재우지 않아 흔들리지 않는다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class ScheduleConstraintViolationBoundaryTest {

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-09-07T09:00:00Z");

    /** Postgres가 붙이는 SQLSTATE. 핸들러가 읽는 값과 같아야 한다. */
    private static final String FOREIGN_KEY_VIOLATION = "23503";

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

    /** {@code POST /v1/schedules}가 없는 카테고리를 가리켰을 때 올라오는 것. */
    @Test
    void namingACategoryThatDoesNotExistFailsWithTheForeignKeySqlState() {
        Schedule schedule = Schedule.create(userId, withCategory(UUID.randomUUID()));

        assertThatThrownBy(() -> schedules.save(schedule))
                .isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(e -> assertThat(sqlStateOf(e)).isEqualTo(FOREIGN_KEY_VIOLATION));
    }

    /** 같은 일정의 알림을 동시에 고친 두 요청 중 진 쪽이 받는 것. */
    /**
     * 같은 알림을 두 번 쓴다. <b>예전에는 여기서 유니크 위반(23505)이 났고</b> 그 코드가 409로
     * 옮겨졌는데, 두 기기가 같은 알림을 동시에 켜는 것은 사용자 눈에 아무 충돌도 아니다 — 원하는
     * 결과가 같다. 이제 {@code ON CONFLICT DO NOTHING}이라 둘 다 성공하고 행은 하나다.
     *
     * <p>23505를 409로 옮기는 매핑 자체는 {@code ApiExceptionHandlerTest}가 계속 본다. 여기서 볼 것은
     * <b>이 경로가 더는 그 코드를 만들지 않는다</b>는 쪽이다.
     */
    @Test
    void writingTheSameReminderTwiceLeavesOneRowAndNoError() {
        UUID scheduleId =
                schedules.save(Schedule.create(userId, withCategory(null))).id();

        reminderJpaRepository.insertIfAbsent(UuidV7.generate(), scheduleId, 10);
        reminderJpaRepository.insertIfAbsent(UuidV7.generate(), scheduleId, 10);

        assertThat(reminderJpaRepository.findByScheduleId(scheduleId))
                .as("두 기기가 같은 알림을 켠 것뿐이다 — 결과가 같으면 충돌이 아니다")
                .hasSize(1);
    }

    private static String sqlStateOf(Throwable e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && sql.getSQLState() != null) {
                return sql.getSQLState();
            }
        }
        return "unknown";
    }

    private static NewSchedule withCategory(UUID categoryId) {
        return new NewSchedule(
                "팀 회의",
                null,
                START_AT,
                START_AT.plusHours(1),
                false,
                "UTC",
                null,
                null,
                categoryId,
                List.of(),
                ScheduleRecurrence.NONE,
                null);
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
