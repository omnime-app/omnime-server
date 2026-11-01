package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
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

import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletedVia;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletion;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.PersonalShift;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.overtime.RemovedShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.overtime.ShiftEnded;
import com.jaeychoi.omnime.domain.schedule.overtime.ShiftOvertimeAnswer;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftSpan;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/**
 * 근무 종료 알림 상태({@code shift_overtime_asks}, V20261031_2142)와 "방금 끝난 근무" 찾기를 실제 Postgres에 건다 — 끝 시각 구간, 연장
 * 예정만큼 늦춘 실제 끝, 지운 근무·나중에 고친 근무·끝난 뒤 기록한 근무는 빠짐, 끊기는 한 번, 답하면 다시 고르지 않음, 근무의 연장 줄 모두 지우기.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class ShiftOvertimeAsksPersistenceTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    /** 11월 3일 데이 근무(07:00~15:00 서울)가 끝나는 순간 = 06:00Z. */
    private static final Instant END = Instant.parse("2026-11-03T06:00:00Z");

    private static final Duration LOOKBACK = Duration.ofMinutes(30);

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
    private JdbcShiftOvertimes overtimes;
    private JdbcShiftOvertimeAsks asks;
    private UUID owner;
    private UUID other;

    @BeforeEach
    void setUp() {
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);
        NamedParameterJdbcTemplate named = new NamedParameterJdbcTemplate(jdbc);
        schedules = new JpaScheduleRepository(scheduleJpaRepository, reminderJpaRepository, transactions);
        overtimes = new JdbcShiftOvertimes(named, cipher);
        asks = new JdbcShiftOvertimeAsks(named, cipher);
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

    /** 11월 3일 데이 근무(그 사람의 근무 종류). 마지막으로 만들거나 고친 때는 그 전날이다(미리 넣은 근무). */
    private Schedule dayShift(UUID user) {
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
        Schedule saved = schedules
                .insertAll(List.of(plain.withPersonalShift(
                        PersonalShift.copyOf(day, "D", "데이", null, 60), span.start(), span.end())))
                .getFirst();
        touchedAt(saved, END.minus(Duration.ofDays(1)));
        return saved;
    }

    private void touchedAt(Schedule schedule, Instant at) {
        jdbc.update("UPDATE schedules SET updated_at = ? WHERE id = ?", at.atOffset(ZoneOffset.UTC), schedule.id());
    }

    private void overtimeAt(Schedule shift, ShiftOvertime overtime, Instant at) {
        overtimes.put(shift.id(), shift.userId(), overtime, at);
    }

    private List<ShiftEnded> endedAt(Instant now) {
        return asks.endedBetween(now.minus(LOOKBACK), now, null, 100).stream()
                .filter(ended -> ended.userId().equals(owner) || ended.userId().equals(other))
                .toList();
    }

    @Test
    void findsAShiftThatJustEndedAndLetsOnlyOneClaimIt() {
        Schedule shift = dayShift(owner);

        assertThat(endedAt(END.minusSeconds(60))).as("아직 끝나지 않았다").isEmpty();
        assertThat(endedAt(END.plusSeconds(60))).singleElement().satisfies(ended -> {
            assertThat(ended.scheduleId()).isEqualTo(shift.id());
            assertThat(ended.userId()).isEqualTo(owner);
            assertThat(ended.personalShiftName()).isEqualTo("데이");
            assertThat(ended.teamShift()).isFalse();
            assertThat(ended.planned()).isNull();
        });
        assertThat(endedAt(END.plus(LOOKBACK).plusSeconds(60)))
                .as("lookback보다 오래전에 끝난 근무는 묻지 않는다")
                .isEmpty();

        assertThat(asks.claim(shift.id(), owner, END.plusSeconds(60))).isTrue();
        assertThat(asks.claim(shift.id(), owner, END.plusSeconds(120)))
                .as("두 번째 끊기는 진다")
                .isFalse();
        assertThat(endedAt(END.plusSeconds(120))).as("물은 근무는 다시 고르지 않는다").isEmpty();
    }

    @Test
    void aDeletedShiftIsNotAsked() {
        Schedule shift = dayShift(owner);
        schedules.deleteById(shift.id(), ScheduleDeletion.by(owner, ScheduleDeletedVia.APP));

        assertThat(endedAt(END.plusSeconds(60))).isEmpty();
        assertThat(asks.claim(shift.id(), owner, END.plusSeconds(60))).isFalse();
    }

    /** 지난날로 옮겼거나 지난 근무를 나중에 적었으면 근무 끝 시각 뒤에 고친(만든) 것이다 — "방금 끝났다"가 아니다. */
    @Test
    void aShiftWrittenOrMovedAfterItsEndIsNotAsked() {
        Schedule shift = dayShift(owner);
        touchedAt(shift, END.plusSeconds(30));

        assertThat(endedAt(END.plusSeconds(60))).isEmpty();
    }

    /** 근무가 끝난 뒤에 남긴 연장은 기록이다 — 이미 남겼으니 묻지 않는다. 끊기도 넣는 순간에 다시 본다. */
    @Test
    void aShiftWhoseOvertimeWasRecordedAfterItEndedIsNotAsked() {
        Schedule shift = dayShift(owner);
        overtimeAt(shift, new ShiftOvertime(60, ShiftOvertime.Side.AFTER, null), END.plusSeconds(10));

        assertThat(endedAt(END.plusSeconds(60))).isEmpty();
        assertThat(endedAt(END.plus(Duration.ofMinutes(61)))).isEmpty();
        assertThat(asks.claim(shift.id(), owner, END.plusSeconds(60))).isFalse();
    }

    /** 근무가 끝나기 전에 남긴 연장 예정(근무 종료 후)은 그 예정이 끝날 때 묻는다 — 예정 값이 함께 실린다. */
    @Test
    void aPlannedOvertimeAfterTheShiftDelaysTheAskUntilThePlanEnds() {
        Schedule shift = dayShift(owner);
        overtimeAt(shift, new ShiftOvertime(120, ShiftOvertime.Side.AFTER, "재고 정리"), END.minusSeconds(3600));

        assertThat(endedAt(END.plusSeconds(60))).as("예정이 끝나기 전").isEmpty();
        assertThat(endedAt(END.plus(Duration.ofMinutes(121)))).singleElement().satisfies(ended -> assertThat(
                        ended.planned())
                .isEqualTo(new ShiftOvertime(120, ShiftOvertime.Side.AFTER, "재고 정리")));
        assertThat(asks.claim(shift.id(), owner, END.plus(Duration.ofMinutes(121))))
                .isTrue();
    }

    /** 조기 출근(근무 시작 전) 예정은 끝 시각을 늦추지 않는다 — 근무가 끝날 때 예정과 함께 묻는다. */
    @Test
    void aPlannedEarlyStartIsAskedAtTheShiftEnd() {
        Schedule shift = dayShift(owner);
        overtimeAt(shift, new ShiftOvertime(30, ShiftOvertime.Side.BEFORE, null), END.minus(Duration.ofDays(1)));

        assertThat(endedAt(END.plusSeconds(60))).singleElement().satisfies(ended -> assertThat(ended.planned())
                .isEqualTo(new ShiftOvertime(30, ShiftOvertime.Side.BEFORE, null)));
    }

    /** [안 했어요]를 묻기 전에 남겨도(다른 길) 그 뒤로 묻지 않는다. 물은 뒤의 답은 물은 시각을 지우지 않는다. */
    @Test
    void anAnswerStopsTheAskAndKeepsWhenItWasAsked() {
        Schedule answeredFirst = dayShift(owner);
        Schedule askedFirst = dayShift(other);

        asks.answer(answeredFirst.id(), owner, ShiftOvertimeAnswer.NONE, END.minusSeconds(600));
        asks.claim(askedFirst.id(), other, END.plusSeconds(60));
        asks.answer(askedFirst.id(), other, ShiftOvertimeAnswer.AS_PLANNED, END.plusSeconds(90));
        asks.answer(askedFirst.id(), other, ShiftOvertimeAnswer.AS_PLANNED, END.plusSeconds(95));

        assertThat(endedAt(END.plusSeconds(120))).isEmpty();
        assertThat(jdbc.queryForObject(
                        "SELECT asked_at IS NOT NULL AND answer = 'AS_PLANNED' FROM shift_overtime_asks"
                                + " WHERE schedule_id = ?",
                        Boolean.class,
                        askedFirst.id()))
                .isTrue();
        assertThat(jdbc.queryForObject(
                        "SELECT asked_at IS NULL AND answer = 'NONE' FROM shift_overtime_asks"
                                + " WHERE schedule_id = ?",
                        Boolean.class,
                        answeredFirst.id()))
                .isTrue();
    }

    @Test
    void theTableRefusesAnUnknownAnswerAndAnEmptyRow() {
        Schedule shift = dayShift(owner);

        assertThatThrownBy(() -> jdbc.update(
                        "INSERT INTO shift_overtime_asks (schedule_id, answer, answered_at) VALUES (?, 'MAYBE', NOW())",
                        shift.id()))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO shift_overtime_asks (schedule_id) VALUES (?)", shift.id()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /** 근무표가 근무를 지울 때 — 그 근무의 연장 줄을 지우고, 누구(일정 주인) 것이 얼마였는지 돌려준다. 열쇠는 일정 하나다(재설계 PR-C). */
    @Test
    void removeAllDropsEveryOvertimeOfTheShiftAndSaysWhoseItWas() {
        Schedule shift = dayShift(owner);
        Schedule untouched = dayShift(other);
        overtimeAt(shift, new ShiftOvertime(100, ShiftOvertime.Side.AFTER, null), END);
        overtimes.put(shift.id(), other, new ShiftOvertime(30, ShiftOvertime.Side.BEFORE, null), END);
        overtimeAt(untouched, new ShiftOvertime(60, ShiftOvertime.Side.AFTER, null), END);
        schedules.deleteById(shift.id(), ScheduleDeletion.by(owner, ScheduleDeletedVia.ROSTER));

        assertThat(overtimes.removeAll(shift.id()))
                .as("주인이 아닌 사람은 남기지 못한다 — 주인의 것 하나")
                .containsExactly(new RemovedShiftOvertime(owner, 100));
        assertThat(overtimes.removeAll(shift.id())).isEmpty();
        assertThat(overtimes.find(untouched.id(), other)).isPresent();
    }
}
