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
import com.jaeychoi.omnime.domain.schedule.model.ShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftAlreadyExistsException;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftDayKey;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftSpan;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/**
 * 개인 근무 칸을 실제 Postgres에 건다(V20261031_2049) — 복사값·근무 날·연장이 그대로 돌아오고, 같은 날 같은 시간대는 부분 유니크
 * 인덱스가 막고(지운 일정은 빠진다), 시간대를 지우면 id만 비고 복사값은 남는다. 연장 칸의 CHECK도 여기서 본다.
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
        day = shiftType("데이", "D", "07:00", "15:00", 0);
        night = shiftType("나이트", "N", "23:00", "07:00", 1);
    }

    @AfterEach
    void cleanUp() {
        // 사람을 지우면 종류 → 시간대(CASCADE) → 일정의 시간대 id(SET NULL)와 일정(CASCADE)이 한 문장에 함께 돈다.
        jdbc.update("DELETE FROM users WHERE id = ?", owner);
    }

    private UUID shiftType(String name, String code, String start, String end, int order) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO category_shift_types (id, category_id, name, code, start_time, end_time, break_minutes,"
                        + " night, color, sort_order) VALUES (?, ?, ?, ?, ?::time, ?::time, 0, false, '#7C3AED', ?)",
                id,
                category,
                name,
                code,
                start,
                end,
                order);
        return id;
    }

    private Schedule shift(UUID typeId, String code, String date, String start, String end) {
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
                        ExternalCalendarLink.none(),
                        List.of()));
        return plain.withPersonalShift(
                PersonalShift.copyOf(typeId, code, code.equals("D") ? "데이" : "나이트", "#7C3AED"),
                span.start(),
                span.end());
    }

    @Test
    void readsBackTheCopiedValuesTheShiftDayAndTheOvertime() {
        Schedule night3 = shift(night, "N", "2026-11-03", "23:00", "07:00");
        Schedule withOvertime = night3.withPersonalShift(
                night3.personalShift().withOvertime(new ShiftOvertime(100, ShiftOvertime.Side.AFTER, "재고 정리")),
                night3.startAt(),
                night3.endAt());

        Schedule saved = schedules.insertAll(List.of(withOvertime)).getFirst();
        Schedule read = schedules.findByIdAndUserId(saved.id(), owner).orElseThrow();

        assertThat(read.personalShift())
                .isEqualTo(new PersonalShift(
                        night,
                        "N",
                        "나이트",
                        "#7C3AED",
                        LocalDate.parse("2026-11-03"),
                        new ShiftOvertime(100, ShiftOvertime.Side.AFTER, "재고 정리")));
        assertThat(read.endAt()).isEqualTo(OffsetDateTime.parse("2026-11-04T07:00+09:00"));
        byte[] note =
                jdbc.queryForObject("SELECT overtime_note_enc FROM schedules WHERE id = ?", byte[].class, read.id());
        assertThat(new String(note, java.nio.charset.StandardCharsets.UTF_8))
                .as("연장 메모는 잠근다")
                .doesNotContain("재고");
        assertThat(jdbc.queryForObject("SELECT shift_date FROM schedules WHERE id = ?", LocalDate.class, read.id()))
                .isEqualTo(LocalDate.parse("2026-11-03"));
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

    @Test
    void keepsTheCopiedValuesWhenTheShiftTypeIsDeleted() {
        Schedule saved = schedules
                .insertAll(List.of(shift(night, "N", "2026-11-03", "23:00", "07:00")))
                .getFirst();
        jdbc.update("UPDATE schedules SET overtime_minutes = 30, overtime_side = 'BEFORE' WHERE id = ?", saved.id());

        jdbc.update("DELETE FROM category_shift_types WHERE id = ?", night);

        PersonalShift kept =
                schedules.findByIdAndUserId(saved.id(), owner).orElseThrow().personalShift();
        assertThat(kept.typeId()).isNull();
        assertThat(kept.code()).isEqualTo("N");
        assertThat(kept.name()).isEqualTo("나이트");
        assertThat(kept.overtime().minutes()).isEqualTo(30);
    }

    @Test
    void deletingTheCategoryKeepsTheShiftSchedules() {
        Schedule saved = schedules
                .insertAll(List.of(shift(day, "D", "2026-11-02", "07:00", "15:00")))
                .getFirst();

        jdbc.update("DELETE FROM schedule_categories WHERE id = ?", category);

        Schedule kept = schedules.findByIdAndUserId(saved.id(), owner).orElseThrow();
        assertThat(kept.categoryId()).isNull();
        assertThat(kept.personalShift().typeId()).isNull();
        assertThat(kept.personalShift().code()).isEqualTo("D");
    }

    @Test
    void checksTheOvertimeColumns() {
        Schedule saved = schedules
                .insertAll(List.of(shift(day, "D", "2026-11-02", "07:00", "15:00")))
                .getFirst();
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

        assertRefused("UPDATE schedules SET overtime_minutes = 0, overtime_side = 'AFTER' WHERE id = ?", saved.id());
        assertRefused("UPDATE schedules SET overtime_minutes = 721, overtime_side = 'AFTER' WHERE id = ?", saved.id());
        assertRefused("UPDATE schedules SET overtime_minutes = 60 WHERE id = ?", saved.id());
        assertRefused("UPDATE schedules SET overtime_side = 'AFTER' WHERE id = ?", saved.id());
        assertRefused("UPDATE schedules SET overtime_minutes = 60, overtime_side = 'DURING' WHERE id = ?", saved.id());
        assertRefused("UPDATE schedules SET overtime_note_enc = '\\x00'::bytea WHERE id = ?", saved.id());
        assertRefused("UPDATE schedules SET overtime_minutes = 60, overtime_side = 'AFTER' WHERE id = ?", plain);
        assertRefused("UPDATE schedules SET shift_code = 'D' WHERE id = ?", plain);

        assertThat(jdbc.update(
                        "UPDATE schedules SET overtime_minutes = 1, overtime_side = 'BEFORE' WHERE id = ?", saved.id()))
                .isEqualTo(1);
        assertThat(jdbc.update(
                        "UPDATE schedules SET overtime_minutes = 720, overtime_side = 'AFTER' WHERE id = ?",
                        saved.id()))
                .isEqualTo(1);
    }

    private void assertRefused(String sql, UUID id) {
        assertThatThrownBy(() -> jdbc.update(sql, id)).isInstanceOf(DataIntegrityViolationException.class);
    }
}
