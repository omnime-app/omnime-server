package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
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
import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.PersonalShift;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftAlreadyExistsException;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftDayKey;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftSpan;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/**
 * 개인 근무를 실제 Postgres에 건다 — 재설계 PR-C부터 근무 곁 줄({@code schedule_shifts}: 시간대·revision·근무 날)이고 값(약칭·이름·색·휴게)은 그
 * revision의 시간대 값이다. 넣은 값·근무 날이 그대로 돌아오고, 시간대를 고쳐도 지난 근무는 넣을 때의 값이다. 같은 날 같은 시간대는 저장소가 시간대를
 * 잠그고 먼저 보며 제약 트리거가 마지막으로 막는다(지운 일정은 빠진다). 근무 종류 밖으로 옮기면 근무 줄이 지워진다. 연장은 따로 된 표다
 * ({@code ShiftOvertimesPersistenceTest}).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class PersonalShiftPersistenceTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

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
    private JdbcShiftDays shiftDays;
    private UUID owner;
    private UUID category;
    private UUID day;
    private UUID night;

    @BeforeEach
    void setUp() {
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);
        schedules = new JpaScheduleRepository(scheduleJpaRepository, reminderJpaRepository, transactions);
        deleted = new JdbcDeletedSchedules(new NamedParameterJdbcTemplate(jdbc), transactions, cipher);
        shiftDays = new JdbcShiftDays(new NamedParameterJdbcTemplate(jdbc));
        owner = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", owner, "사람-" + owner);
        category = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO schedule_categories (id, user_id, name, color, sort_order, type)"
                        + " VALUES (?, ?, '근무', '#637387', 0, 'SHIFT')",
                category,
                owner);
        day = PersonalShiftTypes.shiftType(jdbc, category, "데이", "D", "07:00", "15:00", 30, "#7C3AED", 0);
        night = PersonalShiftTypes.shiftType(jdbc, category, "나이트", "N", "23:00", "07:00", 60, "#7C3AED", 1);
    }

    @AfterEach
    void cleanUp() {
        // 사람을 지우면 일정(CASCADE) → 근무 줄(CASCADE)과 종류 → 시간대(CASCADE)가 한 문장에 함께 돈다.
        jdbc.update("DELETE FROM users WHERE id = ?", owner);
    }

    private Schedule shift(UUID typeId, String code, String date, String start, String end) {
        return shift(typeId, code, date, start, end, ExternalCalendarLink.none());
    }

    private Schedule shift(UUID typeId, String code, String date, String start, String end, ExternalCalendarLink link) {
        ShiftSpan span = ShiftSpan.of(
                LocalDate.parse(date), java.time.LocalTime.parse(start), java.time.LocalTime.parse(end), SEOUL);
        Schedule plain = Schedule.create(
                owner,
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
                        List.of(60),
                        ScheduleRecurrence.NONE,
                        null,
                        link,
                        List.of()));
        return plain.withPersonalShift(
                PersonalShift.copyOf(
                        typeId, code, code.equals("D") ? "데이" : "나이트", "#7C3AED", code.equals("D") ? 30 : 60),
                span.start(),
                span.end());
    }

    @Test
    void readsBackTheCopiedValuesAndTheShiftDay() {
        Schedule saved = schedules
                .insertAll(List.of(shift(night, "N", "2026-11-03", "23:00", "07:00")))
                .getFirst();
        Schedule read = schedules.findByIdAndUserId(saved.id(), owner).orElseThrow();

        assertThat(read.personalShift())
                .isEqualTo(new PersonalShift(night, "N", "나이트", "#7C3AED", 60, LocalDate.parse("2026-11-03")));
        assertThat(read.endAt()).isEqualTo(OffsetDateTime.parse("2026-11-04T07:00+09:00"));
        assertThat(jdbc.queryForMap(
                        "SELECT shift_type_id, shift_type_revision, shift_date FROM schedule_shifts WHERE schedule_id = ?",
                        read.id()))
                .containsEntry("shift_type_id", night)
                .containsEntry("shift_type_revision", 1)
                .containsEntry("shift_date", java.sql.Date.valueOf("2026-11-03"));
        assertThat(read.isShift()).isTrue();
        assertThat(read.isRosterShift()).isFalse();
    }

    @Test
    void refusesTheSameShiftTypeTwiceOnADayButAllowsAnotherType() {
        schedules.insertAll(List.of(shift(day, "D", "2026-11-09", "07:00", "15:00")));
        schedules.insertAll(List.of(shift(night, "N", "2026-11-09", "23:00", "07:00")));

        assertThatThrownBy(() -> schedules.insertAll(List.of(shift(day, "D", "2026-11-09", "08:00", "16:00"))))
                .isInstanceOf(ShiftAlreadyExistsException.class);
        assertThat(shiftDays.taken(List.of(day, night), LocalDate.parse("2026-11-01"), LocalDate.parse("2026-11-30")))
                .containsExactlyInAnyOrder(
                        new ShiftDayKey(day, LocalDate.parse("2026-11-09")),
                        new ShiftDayKey(night, LocalDate.parse("2026-11-09")));
    }

    @Test
    void refusesMovingAShiftOntoADayThatAlreadyHasThatShiftType() {
        schedules.insertAll(List.of(shift(day, "D", "2026-11-09", "07:00", "15:00")));
        Schedule tenth = schedules
                .insertAll(List.of(shift(day, "D", "2026-11-10", "07:00", "15:00")))
                .getFirst();

        assertThatThrownBy(() -> schedules.update(
                        tenth.id(),
                        owner,
                        current -> current.applying(new ScheduleUpdate(
                                null,
                                null,
                                OffsetDateTime.parse("2026-11-09T09:00+09:00"),
                                OffsetDateTime.parse("2026-11-09T17:00+09:00"),
                                null,
                                null,
                                null,
                                null,
                                List.of()))))
                .isInstanceOf(ShiftAlreadyExistsException.class);
        assertThat(schedules
                        .findByIdAndUserId(tenth.id(), owner)
                        .orElseThrow()
                        .personalShift()
                        .date())
                .isEqualTo(LocalDate.parse("2026-11-10"));
    }

    @Test
    void freesTheDayWhenTheShiftIsDeletedAndRefusesToRestoreOverANewOne() {
        Schedule first = schedules
                .insertAll(List.of(shift(day, "D", "2026-11-09", "07:00", "15:00")))
                .getFirst();
        schedules.deleteById(first.id(), ScheduleDeletion.by(owner, ScheduleDeletedVia.APP));
        assertThat(shiftDays.taken(Set.of(day), LocalDate.parse("2026-11-09"), LocalDate.parse("2026-11-09")))
                .isEmpty();

        Schedule again = schedules
                .insertAll(List.of(shift(day, "D", "2026-11-09", "07:00", "15:00")))
                .getFirst();

        assertThat(deleted.restore(owner, first.id())).isEqualTo(RestoreOutcome.SHIFT_TAKEN);
        schedules.deleteById(again.id(), ScheduleDeletion.by(owner, ScheduleDeletedVia.APP));
        assertThat(deleted.restore(owner, first.id())).isEqualTo(RestoreOutcome.RESTORED);
    }

    /** 기기 동기화를 다시 켤 때 되살리기도 같은 날 같은 시간대를 먼저 본다 — 이미 살아 있는 근무가 있으면 되살리지 않고, 요청은 거절되지 않는다. */
    @Test
    void syncReviveSkipsAShiftWhoseDayIsAlreadyTaken() {
        ExternalCalendarLink link = new ExternalCalendarLink("apple_local", "EK-SHIFT");
        Schedule paired = schedules
                .insertAll(List.of(shift(day, "D", "2026-11-10", "07:00", "15:00", link)))
                .getFirst();
        jdbc.update("UPDATE schedules SET deleted_at = NOW(), deleted_via = 'SYNC' WHERE id = ?", paired.id());
        Schedule again = schedules
                .insertAll(List.of(shift(day, "D", "2026-11-10", "07:00", "15:00")))
                .getFirst();

        assertThat(schedules.reviveSyncDeleted(owner, List.of(link))).isEmpty();

        schedules.deleteById(again.id(), ScheduleDeletion.by(owner, ScheduleDeletedVia.APP));
        assertThat(schedules.reviveSyncDeleted(owner, List.of(link)))
                .extracting(Schedule::id)
                .containsExactly(paired.id());
    }

    /** 시간대를 고치면(revision+1, 직전 값은 이력) 지난 근무는 넣을 때의 revision을 가리켜 그 값으로 읽힌다(설계 4-1). */
    @Test
    void keepsTheValuesItWasMadeWithAfterTheShiftTypeChanges() {
        Schedule saved = schedules
                .insertAll(List.of(shift(night, "N", "2026-11-03", "23:00", "07:00")))
                .getFirst();
        jdbc.update(
                """
                INSERT INTO shift_type_history (shift_type_id, revision, name, code, start_time, end_time, break_minutes, night,
                                                color, valid_from, valid_to)
                SELECT id, revision, name, code, start_time, end_time, break_minutes, night, color, created_at, now()
                  FROM shift_types WHERE id = ?
                """,
                night);
        jdbc.update("UPDATE shift_types SET name = '야간', break_minutes = 90, revision = 2 WHERE id = ?", night);

        PersonalShift kept =
                schedules.findByIdAndUserId(saved.id(), owner).orElseThrow().personalShift();
        assertThat(kept).isEqualTo(new PersonalShift(night, "N", "나이트", "#7C3AED", 60, LocalDate.parse("2026-11-03")));

        Schedule fresh = schedules
                .insertAll(List.of(shift(night, "N", "2026-11-04", "23:00", "07:00")
                        .withPersonalShift(
                                PersonalShift.copyOf(night, "N", "야간", "#7C3AED", 90),
                                OffsetDateTime.parse("2026-11-04T23:00+09:00"),
                                OffsetDateTime.parse("2026-11-05T07:00+09:00"))))
                .getFirst();
        assertThat(jdbc.queryForObject(
                        "SELECT shift_type_revision FROM schedule_shifts WHERE schedule_id = ?",
                        Integer.class,
                        fresh.id()))
                .as("새 근무는 지금 값의 revision")
                .isEqualTo(2);
        // 이력에 없는 revision을 가리키면 조용히 빈 값이 아니라 오류다(설계 4-1).
        jdbc.update("UPDATE schedule_shifts SET shift_type_revision = 7 WHERE schedule_id = ?", saved.id());
        assertThatThrownBy(() -> schedules.findByIdAndUserId(saved.id(), owner))
                .hasRootCauseInstanceOf(IllegalStateException.class)
                .hasMessageContaining("no revision 7");
    }

    /** 근무 종류에서 다른 종류로 옮기면 근무 줄을 지운다 — 근무가 아니다(설계 7절 ScheduleShape). */
    @Test
    void movingOutOfTheShiftCategoryEndsTheShift() {
        UUID plain = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO schedule_categories (id, user_id, name, color, sort_order, type)"
                        + " VALUES (?, ?, '일정', '#6366F2', 1, 'PLAIN')",
                plain,
                owner);
        Schedule saved = schedules
                .insertAll(List.of(shift(day, "D", "2026-11-09", "07:00", "15:00")))
                .getFirst();

        Schedule moved = schedules
                .update(
                        saved.id(),
                        owner,
                        current -> current.applying(new ScheduleUpdate(
                                null, null, null, null, null, null, null, null, plain, false, null, null, null, false)))
                .orElseThrow();

        assertThat(moved.personalShift()).isNull();
        assertThat(moved.isShift()).isFalse();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM schedule_shifts WHERE schedule_id = ?", Integer.class, saved.id()))
                .isZero();
    }

    /** 잠금을 지나지 않고 근무 줄을 바로 넣어도 같은 날 같은 시간대 둘은 커밋에서 막힌다(제약 트리거). */
    @Test
    void theTriggerRefusesASecondLiveShiftWrittenWithoutTheLock() {
        schedules.insertAll(List.of(shift(day, "D", "2026-11-09", "07:00", "15:00")));
        UUID bare = schedules
                .save(Schedule.create(
                        owner,
                        new NewSchedule(
                                "근무",
                                null,
                                OffsetDateTime.parse("2026-11-09T07:00+09:00"),
                                OffsetDateTime.parse("2026-11-09T15:00+09:00"),
                                false,
                                "Asia/Seoul",
                                null,
                                null,
                                category,
                                List.of(),
                                ScheduleRecurrence.NONE,
                                null,
                                ExternalCalendarLink.none(),
                                List.of())))
                .id();

        assertThatThrownBy(() -> jdbc.update(
                        "INSERT INTO schedule_shifts (schedule_id, shift_type_id, shift_type_revision, shift_date)"
                                + " VALUES (?, ?, 1, DATE '2026-11-09')",
                        bare,
                        day))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("schedule_shifts_one_per_day");
        assertThat(jdbc.update(
                        "INSERT INTO schedule_shifts (schedule_id, shift_type_id, shift_type_revision, shift_date)"
                                + " VALUES (?, ?, 1, DATE '2026-11-10')",
                        bare,
                        day))
                .as("다른 날이면 받는다")
                .isEqualTo(1);
    }

    @Test
    void keepsTheCopiedValuesWhenTheShiftTypeIsDeleted() {
        Schedule saved = schedules
                .insertAll(List.of(shift(night, "N", "2026-11-03", "23:00", "07:00")))
                .getFirst();
        // 시간대를 지우면 지움 표시만 한다(재설계 4-1) — 지난 근무는 그 시간대를 계속 가리킨다.
        jdbc.update("UPDATE shift_types SET deleted_at = now() WHERE id = ?", night);

        PersonalShift kept =
                schedules.findByIdAndUserId(saved.id(), owner).orElseThrow().personalShift();
        assertThat(kept.typeId()).isEqualTo(night);
        assertThat(kept.code()).isEqualTo("N");
        assertThat(kept.name()).isEqualTo("나이트");
        assertThat(kept.breakMinutes()).as("휴게도 복사값이라 남는다").isEqualTo(60);
    }

    /**
     * 종류 행을 바로 지우면(앱의 종류 지우기가 아니라) 시간대가 함께 사라지려다 근무 줄에 막힌다(RESTRICT). 앱의 길은 근무 줄을 먼저 지운다
     * ({@code CategoryShiftTypesPersistenceTest}), 탈퇴 파기는 일정이 함께 지워져 근무 줄도 사라진다({@link #cleanUp}).
     */
    @Test
    void aShiftTypeCannotVanishUnderAShift() {
        schedules.insertAll(List.of(shift(day, "D", "2026-11-02", "07:00", "15:00")));

        assertRefused("DELETE FROM schedule_categories WHERE id = ?", category);
        assertRefused("DELETE FROM shift_types WHERE id = ?", day);
    }

    @Test
    void refusesACodeWithoutAShiftDay() {
        UUID plain = schedules
                .save(Schedule.create(
                        owner,
                        new NewSchedule(
                                "치과",
                                null,
                                OffsetDateTime.parse("2026-11-02T10:00+09:00"),
                                OffsetDateTime.parse("2026-11-02T11:00+09:00"),
                                false,
                                "Asia/Seoul",
                                null,
                                null,
                                List.of())))
                .id();

        assertThatThrownBy(() -> jdbc.update(
                        "INSERT INTO schedule_shifts (schedule_id, shift_type_id, shift_type_revision) VALUES (?, ?, 1)",
                        plain,
                        day))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(
                        "INSERT INTO schedule_shifts (schedule_id, shift_type_id, shift_type_revision, shift_date)"
                                + " VALUES (?, ?, 0, DATE '2026-11-02')",
                        plain,
                        day))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void refusesANegativeBreak() {
        assertRefused("UPDATE shift_types SET break_minutes = -1 WHERE id = ?", day);
    }

    private void assertRefused(String sql, UUID id) {
        assertThatThrownBy(() -> jdbc.update(sql, id)).isInstanceOf(DataIntegrityViolationException.class);
    }
}
