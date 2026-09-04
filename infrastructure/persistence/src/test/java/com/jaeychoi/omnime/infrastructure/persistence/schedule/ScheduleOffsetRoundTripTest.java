package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.TimeZone;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.AfterEach;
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
 * 저장했다 읽은 일정의 <b>오프셋이 무엇이 되는지</b>를 못 박는다.
 *
 * <p>이 시험이 있는 이유는 여기서 나온 값이 <b>다른 곳의 전제</b>이기 때문이다. AI 변경을 확정 일정에
 * 얹는 쪽은 "시각만 바꾸기"를 대상의 {@code startAt}에 얹는데, 그 값의 오프셋을 그 일정의 시간대로
 * 착각하면 벽시계 숫자가 엉뚱한 시간대에 붙는다. 실제로 그렇게 옮겨진 일정이 있었다.
 *
 * <p><b>{@code start_at}은 {@code TIMESTAMPTZ}이고 Postgres는 오프셋을 저장하지 않는다.</b> 남는 것은
 * 순간뿐이고, 하이버네이트는 그것을 언제나 UTC 오프셋으로 되돌려 준다 — <b>JVM 기본 시간대를 무엇으로
 * 두든 마찬가지다.</b> 그래서 서울 오후 2시로 넣은 일정이 {@code 05:00+00:00}으로 돌아온다. 이 시험이
 * JVM 기본값을 실제로 바꿔 가며 두 번 재는 이유는, "로컬에서는 맞았다"는 증언 때문에 그것이 원인으로
 * 지목됐기 때문이다. 아니었다.
 *
 * <p>그 일정이 어느 시간대에서 잡힌 것인지는 오프셋이 아니라 옆 칸의 {@code timezone}이 든다.
 * <b>돌아온 오프셋에서는 되찾을 수 없다.</b> 벽시계를 되찾아야 하는 쪽은 그 칸을 봐야 한다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class ScheduleOffsetRoundTripTest {

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    /** 서울 9월 5일 오후 2시. 오프셋이 살아남는지가 눈에 띄는 값이다. */
    private static final OffsetDateTime SEOUL_AFTERNOON = OffsetDateTime.parse("2026-09-05T14:00+09:00");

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
    private TimeZone originalTimeZone;

    @BeforeEach
    void setUp() {
        schedules = new JpaScheduleRepository(
                scheduleJpaRepository, reminderJpaRepository, new TransactionTemplate(transactionManager));
        userId = insertUser();
        originalTimeZone = TimeZone.getDefault();
    }

    @AfterEach
    void restoreTimeZone() {
        TimeZone.setDefault(originalTimeZone);
    }

    /** 왕복해도 <b>순간</b>은 그대로다. 잃는 것은 순간이 아니라 그것을 적어 둔 오프셋이다. */
    @Test
    void theStoredInstantSurvivesTheRoundTrip() {
        Schedule saved = save(SEOUL_AFTERNOON);

        Schedule found = reload(saved);

        assertThat(found.startAt().toInstant()).isEqualTo(SEOUL_AFTERNOON.toInstant());
    }

    /** 운영과 같은 조건. JVM 기본이 UTC면 서울 오후 2시가 {@code +00:00}짜리 05:00으로 돌아온다. */
    @Test
    void theOffsetComesBackAsUtcWhenTheJvmRunsInUtc() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        Schedule saved = save(SEOUL_AFTERNOON);

        Schedule found = reload(saved);

        assertThat(found.startAt().getOffset().getTotalSeconds())
                .as("timestamptz는 오프셋을 저장하지 않는다")
                .isZero();
        assertThat(found.startAt().toLocalTime().toString())
                .as("벽시계 숫자가 서울의 것이 아니게 된다")
                .isEqualTo("05:00");
    }

    /**
     * 개발자 맥과 같은 조건인데도 답이 같다. <b>JVM 기본 시간대는 이 값에 아무 영향이 없다</b> —
     * 하이버네이트가 {@code timestamptz}를 UTC로 정규화해 읽기 때문이다. "로컬에서는 맞았다"의 원인이
     * 여기가 아니라는 것을 못 박아 둔다. 이 자리를 다시 의심하지 않기 위한 시험이다.
     */
    @Test
    void theOffsetStillComesBackAsUtcWhenTheJvmRunsInSeoul() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Seoul"));
        Schedule saved = save(SEOUL_AFTERNOON);

        Schedule found = reload(saved);

        assertThat(found.startAt().getOffset().getTotalSeconds()).isZero();
        assertThat(found.startAt().toLocalTime().toString()).isEqualTo("05:00");
    }

    /**
     * <b>되찾을 근거는 {@code timezone} 컬럼에 남아 있다.</b> 오프셋이 무엇으로 돌아오든 이 값과 순간이
     * 있으면 원래 벽시계를 정확히 복원할 수 있다.
     */
    @Test
    void theTimezoneColumnStillCarriesTheZoneTheEventWasScheduledIn() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        Schedule saved = save(SEOUL_AFTERNOON);

        Schedule found = reload(saved);

        assertThat(found.timezone()).isEqualTo(ZoneId.of("Asia/Seoul"));
        assertThat(found.startAt().atZoneSameInstant(found.timezone()).toLocalDateTime())
                .as("순간 + 시간대 컬럼이면 원래 벽시계가 그대로 나온다")
                .isEqualTo("2026-09-05T14:00");
    }

    private Schedule save(OffsetDateTime startAt) {
        return schedules.save(Schedule.create(
                userId,
                new NewSchedule(
                        "청모",
                        null,
                        startAt,
                        startAt.plusHours(1),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.NONE,
                        null)));
    }

    private Schedule reload(Schedule saved) {
        entityManager.flush();
        entityManager.clear();
        return schedules.findByIdAndUserId(saved.id(), userId).orElseThrow();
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
