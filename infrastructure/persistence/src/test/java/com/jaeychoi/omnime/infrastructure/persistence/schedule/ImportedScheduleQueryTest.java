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

import com.jaeychoi.omnime.domain.schedule.model.ImportedScheduleContent;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSource;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetQuery;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetView;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 외부 캘린더에서 가져온 일정을 다시 찾고, 한꺼번에 지우고, 변경·취소 후보에서 빼는 쿼리. 가져온 일정의 원본은 출처 칸이 아니라
 * 캘린더 이음({@code calendar_event_links})에 적히고 거기서 읽힌다 — 이음·연결·{@code read_only}에 기대는 조건이라 실제
 * Postgres에서 확인한다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class ImportedScheduleQueryTest {

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    private static final OffsetDateTime START = OffsetDateTime.parse("2026-09-27T05:00:00Z");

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
        connectNaver();
    }

    @Test
    void findsAnImportedScheduleByItsProviderAndEventId() {
        Schedule imported = schedules.save(imported("uid-1"));

        assertThat(schedules.findImported(userId, "naver_calendar", "uid-1"))
                .get()
                .satisfies(found -> {
                    assertThat(found.id()).isEqualTo(imported.id());
                    assertThat(found.source()).isEqualTo(ScheduleSource.CALENDAR);
                    assertThat(found.origin().channelName()).isEqualTo("네이버 예약");
                });
        assertThat(schedules.findImported(userId, "naver_calendar", "uid-2")).isEmpty();
    }

    /** 원본은 이음에 있고 출처 칸(source_*)은 비어 있다 — 그 칸은 메신저 전용이다. */
    @Test
    void anImportedScheduleKeepsItsOriginInTheLinkNotInTheSourceColumns() {
        Schedule imported = schedules.save(imported("uid-1"));
        entityManager.clear();

        assertThat(entityManager
                        .createNativeQuery(
                                "SELECT concat_ws('|', source, read_only::text, source_platform, source_room_id,"
                                        + " source_channel_name, source_external_message_id) FROM schedules WHERE id = :id")
                        .setParameter("id", imported.id())
                        .getSingleResult())
                .isEqualTo("CALENDAR|true");
        assertThat(schedules.findByIdAndUserId(imported.id(), userId)).get().satisfies(found -> {
            assertThat(found.isReadOnly()).isTrue();
            assertThat(found.origin())
                    .isEqualTo(new ScheduleOrigin("naver_calendar", "/calendar/booking/", "네이버 예약", "uid-1"));
        });
    }

    /** 이음을 잃은 가져온 일정(연결을 먼저 지움·이음을 적지 못함)도 끊을 때 함께 지운다 — 사용자는 그것을 지울 수 없다. */
    @Test
    void deletingAllImportsAlsoRemovesImportsThatLostTheirLink() {
        Schedule orphan = schedules.save(imported("uid-1"));
        entityManager
                .createNativeQuery("DELETE FROM calendar_event_links WHERE schedule_id = :id")
                .setParameter("id", orphan.id())
                .executeUpdate();

        int deleted = schedules.deleteAllImported(userId, "naver_calendar");

        assertThat(deleted).isEqualTo(1);
        assertThat(schedules.findByIdAndUserId(orphan.id(), userId)).isEmpty();
    }

    @Test
    void deletingAllImportsLeavesTheUsersOwnSchedulesAlone() {
        schedules.save(imported("uid-1"));
        schedules.save(imported("uid-2"));
        Schedule mine = schedules.save(Schedule.create(userId, manual()));

        int deleted = schedules.deleteAllImported(userId, "naver_calendar");

        assertThat(deleted).isEqualTo(2);
        assertThat(schedules.findByIdAndUserId(mine.id(), userId)).isPresent();
        assertThat(schedules.findImported(userId, "naver_calendar", "uid-1")).isEmpty();
    }

    @Test
    void importedSchedulesAreNotTargetCandidates() {
        schedules.save(imported("uid-1"));
        Schedule mine = schedules.save(Schedule.create(userId, manual()));

        List<ScheduleTargetView> found =
                schedules.findTargetCandidates(userId, new ScheduleTargetQuery(null, null, null, null, START, 20));

        assertThat(found).extracting(ScheduleTargetView::id).containsExactly(mine.id());
    }

    private Schedule imported(String uid) {
        return Schedule.imported(
                userId,
                new ImportedScheduleContent("OO헤어", null, START, START.plusHours(1), false, "Asia/Seoul", null),
                new ScheduleOrigin("naver_calendar", "/calendar/booking/", "네이버 예약", uid));
    }

    private static NewSchedule manual() {
        return new NewSchedule("내 일정", null, START, START.plusHours(1), false, "UTC", null, null, List.of());
    }

    private void connectNaver() {
        UUID connection = UUID.randomUUID();
        entityManager
                .createNativeQuery(
                        """
                        INSERT INTO calendar_connections (id, user_id, provider_key, reader, direction, status, connected_at)
                        VALUES (:id, :userId, 'naver_calendar', 'SERVER', 'IMPORT_ONLY', 'CONNECTED', now())
                        """)
                .setParameter("id", connection)
                .setParameter("userId", userId)
                .executeUpdate();
        entityManager
                .createNativeQuery(
                        "INSERT INTO calendar_connection_calendars (connection_id, external_calendar_id, name)"
                                + " VALUES (:id, '/calendar/booking/', '네이버 예약')")
                .setParameter("id", connection)
                .executeUpdate();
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
