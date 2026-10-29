package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.schedule.deletion.DeletedSchedule;
import com.jaeychoi.omnime.domain.schedule.deletion.RestoreOutcome;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletedVia;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletion;
import com.jaeychoi.omnime.domain.schedule.model.ImportedScheduleContent;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.model.SchedulePeriod;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSearchCriteria;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/**
 * 지움 표시를 실제 Postgres에 건다 — 지운 일정은 엔티티 읽기(한 건·기간·검색)에서 사라지고, 표식(누가·어떻게)이 남고, 되살릴 수 있게
 * 지운 것만 지운 일정 목록에 나와 같은 id로 돌아온다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class ScheduleSoftDeletePersistenceTest {

    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-11-04T10:00:00+09:00");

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
    private JdbcTemplate jdbc;

    @Autowired
    private DataCipher cipher;

    private JpaScheduleRepository schedules;
    private JdbcDeletedSchedules deleted;
    private UUID owner;

    @BeforeEach
    void setUp() {
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);
        schedules = new JpaScheduleRepository(scheduleJpaRepository, reminderJpaRepository, transactions);
        deleted = new JdbcDeletedSchedules(new NamedParameterJdbcTemplate(jdbc), transactions, cipher);
        owner = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", owner, "사람-" + owner);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM users WHERE id = ?", owner);
    }

    @Test
    void hidesADeletedScheduleFromEveryEntityReadAndKeepsWhoAndHow() {
        Schedule dentist = schedules.save(Schedule.create(owner, schedule("치과", List.of(10))));

        schedules.deleteById(dentist.id(), ScheduleDeletion.by(owner, ScheduleDeletedVia.APP));
        schedules.deleteById(dentist.id(), ScheduleDeletion.by(owner, ScheduleDeletedVia.PROPOSAL));

        assertThat(schedules.findByIdAndUserId(dentist.id(), owner)).isEmpty();
        assertThat(schedules.findAllByIdInAndUserId(List.of(dentist.id()), owner))
                .isEmpty();
        assertThat(schedules.findOverlapping(owner, START_AT.minusDays(1), START_AT.plusDays(1)))
                .isEmpty();
        assertThat(schedules
                        .search(owner, new ScheduleSearchCriteria("치과", null, SchedulePeriod.ALL), START_AT, 10)
                        .content())
                .isEmpty();
        assertThat(jdbc.queryForObject(
                        "SELECT deleted_via || ':' || (deleted_by = ?) FROM schedules WHERE id = ?",
                        String.class,
                        owner,
                        dentist.id()))
                .as("이미 지운 일정을 다시 지우면 먼저 적힌 표식이 남는다")
                .isEqualTo("APP:true");
        long version = jdbc.queryForObject("SELECT version FROM schedules WHERE id = ?", Long.class, dentist.id());
        assertThat(scheduleJpaRepository.bumpVersion(dentist.id(), owner, version))
                .as("벌크 버전 올리기(회차 예외 쓰기)도 지운 일정을 건드리지 않는다")
                .isZero();
    }

    @Test
    void listsAndRestoresWhatTheOwnerDeletedUnderTheSameId() {
        Schedule dentist = schedules.save(Schedule.create(owner, schedule("치과", List.of(10, 30))));
        schedules.deleteById(dentist.id(), ScheduleDeletion.by(owner, ScheduleDeletedVia.PROPOSAL));

        List<DeletedSchedule> recent = deleted.recentOf(owner, Instant.now().minusSeconds(60), 10);

        assertThat(recent).singleElement().satisfies(found -> {
            assertThat(found.id()).isEqualTo(dentist.id());
            assertThat(found.title()).isEqualTo("치과");
            assertThat(found.via()).isEqualTo(ScheduleDeletedVia.PROPOSAL);
        });
        assertThat(deleted.find(UUID.randomUUID(), dentist.id())).as("남의 것은 없다").isEmpty();
        assertThat(deleted.restore(UUID.randomUUID(), dentist.id())).isEqualTo(RestoreOutcome.NOT_FOUND);

        assertThat(deleted.restore(owner, dentist.id())).isEqualTo(RestoreOutcome.RESTORED);
        assertThat(schedules.findByIdAndUserId(dentist.id(), owner))
                .get()
                .satisfies(back -> assertThat(back.reminderMinutesBeforeList()).containsExactlyInAnyOrder(10, 30));
        assertThat(deleted.recentOf(owner, Instant.now().minusSeconds(60), 10)).isEmpty();
        assertThat(deleted.restore(owner, dentist.id())).as("이미 살아 있어도 되살린 것이다").isEqualTo(RestoreOutcome.RESTORED);
    }

    /** 함께하던 사람이 있던 일정은 되살리면 그 사람에게도 다시 나타난다 — 멤버 줄은 지워도 남는다. 혼자 쓰던 일정은 아니다. */
    @Test
    void tellsWhetherBringingItBackReachesOthers() {
        UUID friend = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", friend, "사람-" + friend);
        Schedule alone = schedules.save(Schedule.create(owner, schedule("치과", List.of())));
        Schedule together = schedules.save(Schedule.create(owner, schedule("저녁", List.of())));
        jdbc.update(
                "INSERT INTO schedule_members (schedule_id, user_id, role, joined_at) VALUES (?, ?, 'VIEWER', NOW())",
                together.id(),
                friend);
        schedules.deleteById(alone.id(), ScheduleDeletion.by(owner, ScheduleDeletedVia.APP));
        schedules.deleteById(together.id(), ScheduleDeletion.by(owner, ScheduleDeletedVia.APP));

        try {
            assertThat(deleted.find(owner, alone.id()).orElseThrow().reachesOthers())
                    .isFalse();
            assertThat(deleted.find(owner, together.id()).orElseThrow().reachesOthers())
                    .isTrue();
        } finally {
            jdbc.update("DELETE FROM users WHERE id = ?", friend);
        }
    }

    /** 동기화가 지운 것은 원본이 다시 가져온다 — 지운 일정 목록에도, 되살리기에도 없다. */
    @Test
    void neitherListsNorRestoresWhatTheSyncDeleted() {
        Schedule booking = schedules.save(Schedule.imported(
                owner,
                new ImportedScheduleContent("미용실", null, START_AT, START_AT.plusHours(1), false, "Asia/Seoul", null),
                new ScheduleOrigin("naver_calendar", null, null, "evt-1")));

        assertThat(schedules.deleteAllImported(owner, "naver_calendar")).isEqualTo(1);

        assertThat(schedules.findByIdAndUserId(booking.id(), owner)).isEmpty();
        assertThat(deleted.recentOf(owner, Instant.now().minusSeconds(60), 10)).isEmpty();
        assertThat(deleted.restore(owner, booking.id())).isEqualTo(RestoreOutcome.NOT_FOUND);
        assertThat(schedules.deleteAllImported(owner, "naver_calendar"))
                .as("다시 지울 것이 없다")
                .isZero();

        assertThat(schedules.reviveImported(owner, "naver_calendar", "evt-1"))
                .as("다시 이으면 같은 예약이 같은 id로 돌아온다")
                .get()
                .extracting(Schedule::id)
                .isEqualTo(booking.id());
        assertThat(schedules.reviveImported(owner, "naver_calendar", "evt-1")).isEmpty();
    }

    /** 정기 작업(함께하는 챌린지 저녁 알림, 시작한 모임 일정의 기다리는 요청 닫기)은 지운 일정을 집지 않는다. */
    @Test
    void scheduledJobsSkipADeletedSchedule() {
        Schedule challenge = schedules.save(Schedule.create(owner, schedule("함께 달리기", List.of())));
        UUID member = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", member, "사람-" + member);
        try {
            jdbc.update(
                    "INSERT INTO schedule_member_periods (schedule_id, user_id, started_at) VALUES (?, ?, NOW())",
                    challenge.id(),
                    member);
            jdbc.update(
                    "INSERT INTO team_schedule_requests (id, schedule_id, user_id, kind, status, created_at)"
                            + " VALUES (?, ?, ?, 'INVITE', 'PENDING', NOW())",
                    UUID.randomUUID(),
                    challenge.id(),
                    member);
            NamedParameterJdbcTemplate named = new NamedParameterJdbcTemplate(jdbc);
            JdbcTogetherLedger ledger = new JdbcTogetherLedger(named);
            JdbcTeamScheduleRecords records =
                    new JdbcTeamScheduleRecords(named, new TransactionTemplate(transactionManager));
            Instant afterStart = START_AT.plusDays(1).toInstant();
            assertThat(ledger.ownersOfSchedulesWithOpenPeriods()).containsKey(challenge.id());
            assertThat(records.pendingStartedBy(TeamRequestKind.INVITE, afterStart, null, 100))
                    .extracting(TeamScheduleRequest::scheduleId)
                    .contains(challenge.id());

            schedules.deleteById(challenge.id(), ScheduleDeletion.by(owner, ScheduleDeletedVia.APP));

            assertThat(ledger.ownersOfSchedulesWithOpenPeriods()).doesNotContainKey(challenge.id());
            assertThat(records.pendingStartedBy(TeamRequestKind.INVITE, afterStart, null, 100))
                    .extracting(TeamScheduleRequest::scheduleId)
                    .doesNotContain(challenge.id());
        } finally {
            jdbc.update("DELETE FROM users WHERE id = ?", member);
        }
    }

    private static NewSchedule schedule(String title, List<Integer> reminders) {
        return new NewSchedule(
                title, null, START_AT, START_AT.plusHours(1), false, "Asia/Seoul", null, null, reminders);
    }
}
