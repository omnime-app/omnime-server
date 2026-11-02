package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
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

import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletedVia;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletion;
import com.jaeychoi.omnime.domain.schedule.lunar.LunarCalendarKind;
import com.jaeychoi.omnime.domain.schedule.lunar.LunarEdit;
import com.jaeychoi.omnime.domain.schedule.lunar.ScheduleLunar;
import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 음력 곁 줄({@code schedule_lunar_dates})이 일정과 함께 적히고 읽힌다 — 한 건 저장·묶음 넣기·고치기·기간 조회 모두. 지움 표시는 줄을 남기고
 * 진짜 삭제는 외래 키가 함께 지운다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class ScheduleLunarPersistenceTest {

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    /** 자료 파일에서 2026-10-30은 음력 9월 20일이다(공유 사례표의 첫 사례). */
    private static final LocalDate NINE_TWENTY = LocalDate.of(2026, 10, 30);

    private static final ScheduleLunar LUNAR = new ScheduleLunar(LunarCalendarKind.KOREAN, 9, 20, false);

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
    void savedLunarScheduleReadsBackItsLunarDate() {
        Schedule saved = schedules.save(Schedule.create(userId, input(LUNAR)));

        assertThat(saved.lunar()).isEqualTo(LUNAR);
        assertThat(reread(saved).lunar()).isEqualTo(LUNAR);
        assertThat(lunarRows(saved.id())).isEqualTo(1);
    }

    @Test
    void solarScheduleHasNoLunarRow() {
        Schedule saved = schedules.save(Schedule.create(userId, input(null)));

        assertThat(reread(saved).lunar()).isNull();
        assertThat(lunarRows(saved.id())).isZero();
    }

    @Test
    void batchInsertWritesLunarRows() {
        List<Schedule> saved = schedules.insertAll(
                List.of(Schedule.create(userId, input(LUNAR)), Schedule.create(userId, input(null))));

        assertThat(saved.get(0).lunar()).isEqualTo(LUNAR);
        assertThat(reread(saved.get(0)).lunar()).isEqualTo(LUNAR);
        assertThat(reread(saved.get(1)).lunar()).isNull();
    }

    @Test
    void updateToSolarRemovesTheRowAndKeepingFollowsTheMovedDay() {
        Schedule saved = schedules.save(Schedule.create(userId, input(LUNAR)));

        Schedule moved = schedules
                .update(saved.id(), userId, current -> current.applying(move(saved, LunarEdit.KEEP)))
                .orElseThrow();
        assertThat(reread(moved).lunar()).isEqualTo(new ScheduleLunar(LunarCalendarKind.KOREAN, 9, 21, false));

        Schedule solar = schedules
                .update(saved.id(), userId, current -> current.applying(move(current, LunarEdit.CLEAR)))
                .orElseThrow();
        assertThat(solar.lunar()).isNull();
        assertThat(reread(solar).lunar()).isNull();
        assertThat(lunarRows(saved.id())).isZero();
    }

    @Test
    void rangeQueryLoadsTheLunarDateOfASeriesStartedYearsAgo() {
        Schedule saved = schedules.save(Schedule.create(userId, input(LUNAR)));
        entityManager.flush();
        entityManager.clear();

        List<Schedule> found = schedules.findOverlapping(
                userId,
                LocalDate.of(2027, 10, 1).atStartOfDay(SEOUL).toOffsetDateTime(),
                LocalDate.of(2027, 11, 1).atStartOfDay(SEOUL).toOffsetDateTime());

        assertThat(found).extracting(Schedule::id).containsExactly(saved.id());
        assertThat(found.getFirst().lunar()).isEqualTo(LUNAR);
    }

    @Test
    void softDeleteKeepsTheRowAndHardDeleteCascades() {
        Schedule saved = schedules.save(Schedule.create(userId, input(LUNAR)));

        schedules.deleteById(saved.id(), ScheduleDeletion.by(userId, ScheduleDeletedVia.APP));
        assertThat(lunarRows(saved.id())).isEqualTo(1);

        entityManager
                .createNativeQuery("DELETE FROM schedules WHERE id = :id")
                .setParameter("id", saved.id())
                .executeUpdate();
        assertThat(lunarRows(saved.id())).isZero();
    }

    private Schedule reread(Schedule saved) {
        entityManager.flush();
        entityManager.clear();
        return schedules.findByIdAndUserId(saved.id(), userId).orElseThrow();
    }

    private int lunarRows(UUID scheduleId) {
        entityManager.flush();
        return ((Number) entityManager
                        .createNativeQuery("SELECT COUNT(*) FROM schedule_lunar_dates WHERE schedule_id = :id")
                        .setParameter("id", scheduleId)
                        .getSingleResult())
                .intValue();
    }

    /** 하루 뒤로 옮기는 수정. */
    private static ScheduleUpdate move(Schedule schedule, LunarEdit lunar) {
        OffsetDateTime start = schedule.startAt().plusDays(1);
        return new ScheduleUpdate(
                null,
                null,
                start,
                start.plusHours(1),
                null,
                null,
                null,
                null,
                null,
                false,
                null,
                null,
                null,
                null,
                null,
                null,
                false,
                null,
                false,
                null,
                lunar);
    }

    private static NewSchedule input(ScheduleLunar lunar) {
        OffsetDateTime start = NINE_TWENTY.atTime(9, 0).atZone(SEOUL).toOffsetDateTime();
        return new NewSchedule(
                "엄마 생신",
                null,
                start,
                start.plusHours(1),
                false,
                "Asia/Seoul",
                null,
                null,
                null,
                List.of(),
                ScheduleRecurrence.YEARLY,
                null,
                ExternalCalendarLink.none(),
                List.of(),
                null,
                List.of(),
                lunar);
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
