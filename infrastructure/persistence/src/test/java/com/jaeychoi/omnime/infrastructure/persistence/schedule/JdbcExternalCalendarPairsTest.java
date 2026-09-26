package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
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

import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.port.ExternalCalendarPairs.Pair;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 외부 캘린더 짝을 실제 Postgres에 건다 — 만들 때 적은 방향이 저장을 거쳐 그대로 읽히는지, 그리고 짝 목록이 소유한 그
 * 제공자의 짝만 id 순으로 훑는지.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class JdbcExternalCalendarPairsTest {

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
    private JdbcTemplate jdbc;

    private JpaScheduleRepository schedules;
    private JdbcExternalCalendarPairs pairs;
    private UUID owner;
    private UUID other;

    @BeforeEach
    void setUp() {
        schedules = new JpaScheduleRepository(
                scheduleJpaRepository, reminderJpaRepository, new TransactionTemplate(transactionManager));
        pairs = new JdbcExternalCalendarPairs(new NamedParameterJdbcTemplate(jdbc));
        owner = user();
        other = user();
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", owner, other);
    }

    /** 방향은 새 칸 하나에 담긴다. 저장과 읽기 어느 한쪽이 빠뜨리면 끄기가 가져온 사본을 우리 원본으로 읽고 남긴다. */
    @Test
    void keepsTheDirectionOfThePairThroughSaveAndUpdate() {
        Schedule imported = schedules.save(Schedule.create(owner, paired("EK-1")));
        Schedule exported = schedules.save(Schedule.create(owner, unpaired()));
        schedules.update(exported.id(), owner, current -> current.applying(pairing("EK-2", false)));

        assertThat(schedules
                        .findByIdAndUserId(imported.id(), owner)
                        .orElseThrow()
                        .externalCalendar())
                .isEqualTo(new ExternalCalendarLink(APPLE, "EK-1", true));
        assertThat(schedules
                        .findByIdAndUserId(exported.id(), owner)
                        .orElseThrow()
                        .externalCalendar())
                .isEqualTo(new ExternalCalendarLink(APPLE, "EK-2", false));

        schedules.update(imported.id(), owner, current -> current.applying(pairing(null, true)));

        assertThat(jdbc.queryForObject(
                        "SELECT external_calendar_imported FROM schedules WHERE id = ?", Boolean.class, imported.id()))
                .isFalse();
    }

    @Test
    void listsOnlyOwnedPairsOfTheProviderInIdOrderAndTellsWhichAreShared() {
        Schedule first = schedules.save(Schedule.create(owner, paired("EK-1")));
        Schedule second = schedules.save(Schedule.create(owner, paired("EK-2")));
        schedules.save(Schedule.create(owner, unpaired()));
        schedules.save(Schedule.create(owner, pairedWith("google_calendar", "G-1")));
        schedules.save(Schedule.create(other, paired("EK-3")));
        jdbc.update(
                "INSERT INTO schedule_members (schedule_id, user_id, role, joined_at) VALUES (?, ?, 'VIEWER', NOW())",
                second.id(),
                other);

        List<Pair> listed = pairs.page(owner, APPLE, Optional.empty(), 10);

        assertThat(listed)
                .containsExactly(new Pair(first.id(), "EK-1", true, false), new Pair(second.id(), "EK-2", true, true));
    }

    @Test
    void continuesAfterTheGivenIdAndStopsAtTheLimit() {
        List<UUID> ids = List.of(
                        schedules.save(Schedule.create(owner, paired("EK-1"))),
                        schedules.save(Schedule.create(owner, paired("EK-2"))),
                        schedules.save(Schedule.create(owner, paired("EK-3"))))
                .stream()
                .map(Schedule::id)
                .sorted()
                .toList();

        assertThat(pairs.page(owner, APPLE, Optional.empty(), 2))
                .extracting(Pair::scheduleId)
                .containsExactly(ids.get(0), ids.get(1));
        assertThat(pairs.page(owner, APPLE, Optional.of(ids.get(1)), 2))
                .extracting(Pair::scheduleId)
                .containsExactly(ids.get(2));
    }

    private static NewSchedule paired(String eventId) {
        return pairedWith(APPLE, eventId);
    }

    private static NewSchedule pairedWith(String provider, String eventId) {
        return new NewSchedule(
                "병원",
                null,
                START_AT,
                START_AT.plusHours(1),
                false,
                "Asia/Seoul",
                null,
                null,
                null,
                List.of(),
                ScheduleRecurrence.NONE,
                null,
                new ExternalCalendarLink(provider, eventId));
    }

    private static NewSchedule unpaired() {
        return new NewSchedule("회의", null, START_AT, START_AT.plusHours(1), false, "Asia/Seoul", null, null, List.of());
    }

    private static ScheduleUpdate pairing(String eventId, boolean clear) {
        return new ScheduleUpdate(
                null,
                null,
                null,
                null,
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
                false,
                new ExternalCalendarLink(eventId == null ? null : APPLE, eventId),
                clear);
    }

    private UUID user() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", id, "사용자-" + id);
        return id;
    }
}
