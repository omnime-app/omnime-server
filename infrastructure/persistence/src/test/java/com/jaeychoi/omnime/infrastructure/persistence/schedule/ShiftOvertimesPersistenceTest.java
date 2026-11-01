package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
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

import com.jaeychoi.omnime.domain.schedule.deletion.RestoreOutcome;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletedVia;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletion;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.PersonalShift;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftSpan;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/**
 * 근무의 연장 표({@code shift_overtimes}, V20261031_2330)를 실제 Postgres에 건다 — 길이·쪽 CHECK, 한 사람 한 근무에 하나(기본 키), 메모 잠금,
 * 읽기 범위(남긴 사람 = 일정 주인 = 보는 사람, 살아 있는 일정), 일정·사람을 진짜로 지우면 함께 지워지고 지움 표시로는 남는 것.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class ShiftOvertimesPersistenceTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final Instant AT = Instant.parse("2026-11-03T08:00:00Z");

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
    private JdbcShiftOvertimes overtimes;
    private UUID owner;
    private UUID other;

    @BeforeEach
    void setUp() {
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);
        NamedParameterJdbcTemplate named = new NamedParameterJdbcTemplate(jdbc);
        schedules = new JpaScheduleRepository(scheduleJpaRepository, reminderJpaRepository, transactions);
        deleted = new JdbcDeletedSchedules(named, transactions, cipher);
        overtimes = new JdbcShiftOvertimes(named, cipher);
        owner = person("주인");
        other = person("다른 사람");
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", owner, other);
    }

    private UUID person(String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", id, name + "-" + id);
        return id;
    }

    private Schedule shift(UUID user) {
        UUID category = PersonalShiftTypes.shiftCategory(jdbc, user);
        UUID day = PersonalShiftTypes.shiftType(jdbc, category, "데이", "D", "07:00", "15:00", 60, null, 0);
        ShiftSpan span = ShiftSpan.of(LocalDate.parse("2026-11-03"), LocalTime.of(7, 0), LocalTime.of(15, 0), SEOUL);
        Schedule plain = Schedule.create(
                user,
                new NewSchedule(
                        "근무",
                        null,
                        span.start(),
                        span.end(),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        category,
                        List.of(),
                        ScheduleRecurrence.NONE,
                        null));
        return schedules
                .insertAll(List.of(plain.withPersonalShift(
                        PersonalShift.copyOf(day, "D", "데이", null, 60), span.start(), span.end())))
                .getFirst();
    }

    @Test
    void storesOneOvertimePerPersonAndShiftWithTheNoteSealed() {
        Schedule shift = shift(owner);

        overtimes.put(shift.id(), owner, new ShiftOvertime(100, ShiftOvertime.Side.AFTER, "재고 정리"), AT);
        overtimes.put(shift.id(), owner, new ShiftOvertime(40, ShiftOvertime.Side.BEFORE, "조기 출근"), AT.plusSeconds(60));

        assertThat(overtimes.find(shift.id(), owner))
                .contains(new ShiftOvertime(40, ShiftOvertime.Side.BEFORE, "조기 출근"));
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM shift_overtimes WHERE schedule_id = ?", Integer.class, shift.id()))
                .isEqualTo(1);
        byte[] note = jdbc.queryForObject(
                "SELECT note_enc FROM shift_overtimes WHERE schedule_id = ?", byte[].class, shift.id());
        assertThat(new String(note, StandardCharsets.UTF_8)).as("메모는 잠근다").doesNotContain("출근");
        assertThat(overtimes.recordedAt(shift.id(), owner)).as("마지막으로 고친 때").contains(AT.plusSeconds(60));
        assertThat(overtimes.recordedAt(shift.id(), other)).as("남의 줄은 없다").isEmpty();
        assertThat(overtimes.remove(shift.id(), owner)).isTrue();
        assertThat(overtimes.remove(shift.id(), owner)).isFalse();
        assertThat(overtimes.recordedAt(shift.id(), owner)).isEmpty();
    }

    @Test
    void checksTheLengthTheSideAndTheKey() {
        Schedule shift = shift(owner);
        String insert = "INSERT INTO shift_overtimes (schedule_id, minutes, side) VALUES (?, ?, ?)";

        assertRefused(insert, shift.id(), 0, "AFTER");
        assertRefused(insert, shift.id(), 721, "AFTER");
        assertRefused(insert, shift.id(), 60, "DURING");
        assertRefused(insert, shift.id(), 60, null);
        assertRefused(insert, UUID.randomUUID(), 60, "AFTER");

        assertThat(jdbc.update(insert, shift.id(), 1, "BEFORE")).isEqualTo(1);
        assertRefused(insert, shift.id(), 720, "AFTER");
        assertThat(jdbc.update("UPDATE shift_overtimes SET minutes = 720 WHERE schedule_id = ?", shift.id()))
                .isEqualTo(1);
        // 열쇠는 일정 하나다(재설계 PR-C) — 남긴 사람은 늘 일정 주인이라 칸이 없다. 남이 남기려 하면 저장소가 받지 않는다.
        overtimes.put(shift.id(), other, new ShiftOvertime(30, ShiftOvertime.Side.AFTER, null), AT);
        assertThat(jdbc.queryForObject(
                        "SELECT minutes FROM shift_overtimes WHERE schedule_id = ?", Integer.class, shift.id()))
                .isEqualTo(720);
    }

    @Test
    void readsOnlyTheViewersOwnOvertimeOnTheirOwnLiveShift() {
        Schedule mine = shift(owner);
        Schedule theirs = shift(other);
        overtimes.put(mine.id(), owner, new ShiftOvertime(60, ShiftOvertime.Side.AFTER, null), AT);
        overtimes.put(theirs.id(), other, new ShiftOvertime(90, ShiftOvertime.Side.AFTER, null), AT);
        // 주인이 아닌 사람은 남기지 못한다 — 주인의 줄이 그대로다.
        overtimes.put(mine.id(), other, new ShiftOvertime(30, ShiftOvertime.Side.BEFORE, null), AT);

        assertThat(overtimes.mineOf(owner, List.of(mine.id(), theirs.id())))
                .containsOnlyKeys(mine.id())
                .containsEntry(mine.id(), new ShiftOvertime(60, ShiftOvertime.Side.AFTER, null));
        assertThat(overtimes.mineOf(other, List.of(mine.id(), theirs.id()))).containsOnlyKeys(theirs.id());
        assertThat(overtimes.find(mine.id(), other)).isEmpty();
        assertThat(overtimes.mineOf(owner, List.of())).isEmpty();
    }

    @Test
    void aSoftDeletedShiftHidesItsOvertimeAndRestoringBringsItBack() {
        Schedule shift = shift(owner);
        overtimes.put(shift.id(), owner, new ShiftOvertime(60, ShiftOvertime.Side.AFTER, "남김"), AT);

        schedules.deleteById(shift.id(), ScheduleDeletion.by(owner, ScheduleDeletedVia.APP));

        assertThat(overtimes.find(shift.id(), owner)).isEmpty();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM shift_overtimes WHERE schedule_id = ?", Integer.class, shift.id()))
                .as("지움 표시로는 딸린 줄이 남는다")
                .isEqualTo(1);
        assertThat(deleted.restore(owner, shift.id())).isEqualTo(RestoreOutcome.RESTORED);
        assertThat(overtimes.find(shift.id(), owner)).contains(new ShiftOvertime(60, ShiftOvertime.Side.AFTER, "남김"));
    }

    @Test
    void reallyDeletingTheShiftOrThePersonTakesTheOvertimeAway() {
        Schedule first = shift(owner);
        Schedule second = shift(owner);
        overtimes.put(first.id(), owner, new ShiftOvertime(60, ShiftOvertime.Side.AFTER, null), AT);
        overtimes.put(second.id(), owner, new ShiftOvertime(60, ShiftOvertime.Side.AFTER, null), AT);

        jdbc.update("DELETE FROM schedules WHERE id = ?", first.id());
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM shift_overtimes WHERE schedule_id = ?", Integer.class, first.id()))
                .isZero();

        jdbc.update("DELETE FROM users WHERE id = ?", owner);
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM shift_overtimes WHERE schedule_id = ?", Integer.class, second.id()))
                .isZero();
    }

    @Test
    void theOldOvertimeColumnsAreGone() {
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM information_schema.columns WHERE table_name = 'schedules'"
                                + " AND column_name LIKE 'overtime%'",
                        Integer.class))
                .isZero();
    }

    private void assertRefused(String sql, Object... args) {
        assertThatThrownBy(() -> jdbc.update(sql, args)).isInstanceOf(DataIntegrityViolationException.class);
    }
}
