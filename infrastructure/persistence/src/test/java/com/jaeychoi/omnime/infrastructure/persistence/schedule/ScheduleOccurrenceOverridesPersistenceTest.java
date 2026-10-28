package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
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
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetQuery;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetView;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 회차 예외 표를 실제 Postgres에 건다 — CHECK 넷, 일정 삭제의 CASCADE, 봉인 칸, 옮겨 온 회차의 계열 데려오기, 버전 올리기와
 * 경합, 계열 저장의 정리. 목으로는 제약도 SQL도 증명할 수 없다.
 *
 * <p>테스트 트랜잭션을 쓰지 않는다({@code NOT_SUPPORTED}) — 경합 시험에서 두 트랜잭션이 서로의 커밋을 봐야 한다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class ScheduleOccurrenceOverridesPersistenceTest {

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
    private ScheduleOccurrenceOverrideJpaRepository overrideJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;

    private JpaScheduleOccurrenceOverrides overrides;
    private JpaScheduleRepository schedules;
    private UUID userId;

    @BeforeEach
    void setUp() {
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);
        overrides = new JpaScheduleOccurrenceOverrides(
                overrideJpaRepository, scheduleJpaRepository, reminderJpaRepository, transactions);
        schedules = new JpaScheduleRepository(scheduleJpaRepository, reminderJpaRepository, transactions, overrides);
        userId = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", userId, "재영-" + userId);
    }

    @Test
    void readsBackAMovedOccurrenceAndSealsItsNameAndPlace() {
        Schedule weekly = schedules.save(weeklyMeeting(List.of()));
        OccurrenceOverride moved = OccurrenceOverride.of(
                LocalDate.of(2026, 9, 28),
                at("2026-09-30T14:00:00+09:00"),
                at("2026-09-30T15:00:00+09:00"),
                false,
                "산부인과 동행",
                "강남 세브란스");

        overrides.write(weekly.id(), userId, moved.date(), (schedule, current) -> Optional.of(moved));

        assertThat(overrides.of(weekly.id()).on(moved.date()))
                .hasValueSatisfying(read -> assertThat(read.sameAs(moved)).isTrue());
        byte[] sealed = jdbc.queryForObject(
                "SELECT title_enc FROM schedule_occurrence_overrides WHERE schedule_id = ?", byte[].class, weekly.id());
        assertThat(new String(sealed, StandardCharsets.UTF_8)).doesNotContain("산부인과");
    }

    /** CHECK 넷이 모양이 어긋난 행을 막는다 — 도메인을 거치지 않은 쓰기에도. */
    @Test
    void refusesMalformedRows() {
        Schedule weekly = schedules.save(weeklyMeeting(List.of()));
        String insert =
                """
                INSERT INTO schedule_occurrence_overrides
                    (schedule_id, occurrence_date, user_id, cancelled, start_at, end_at, all_day)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """;
        LocalDate date = LocalDate.of(2026, 9, 28);
        OffsetDateTime start = at("2026-09-30T14:00:00+09:00");

        assertThatThrownBy(() -> jdbc.update(insert, weekly.id(), date, userId, true, start, start, false))
                .as("지운 회차는 다른 칸을 갖지 않는다")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, weekly.id(), date, userId, false, null, null, null))
                .as("지우지 않은 예외는 무엇이든 하나는 바꾼다")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, weekly.id(), date, userId, false, start, start, null))
                .as("시작과 종일은 짝이다")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, weekly.id(), date, userId, false, start, null, false))
                .as("종일이 아니면 끝이 있어야 한다")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(
                        () -> jdbc.update(insert, weekly.id(), date, userId, false, start, start.minusHours(1), false))
                .as("끝이 시작보다 앞설 수 없다")
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void deletingTheSeriesKeepsItsOverridesForARestore() {
        Schedule weekly = schedules.save(weeklyMeeting(List.of()));
        overrides.write(
                weekly.id(),
                userId,
                LocalDate.of(2026, 9, 28),
                (schedule, current) -> Optional.of(OccurrenceOverride.cancelled(LocalDate.of(2026, 9, 28))));

        schedules.deleteById(weekly.id(), ScheduleDeletion.by(userId, ScheduleDeletedVia.APP));

        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM schedule_occurrence_overrides WHERE schedule_id = ?",
                        Integer.class,
                        weekly.id()))
                .isEqualTo(1);
    }

    /** OVR-05. 끝난 계열의 마지막 회차를 끝 뒤로 옮기면 계열의 칸은 기간 밖인데도 그 기간의 조회가 계열을 데려온다. */
    @Test
    void rangeBringsASeriesWhoseMovedOccurrenceLandsInTheWindow() {
        Schedule daily = schedules.save(Schedule.create(
                userId,
                new NewSchedule(
                        "아침 운동",
                        null,
                        at("2026-09-21T10:00:00+09:00"),
                        at("2026-09-21T11:00:00+09:00"),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.DAILY,
                        at("2026-09-30T10:00:00+09:00"))));
        OffsetDateTime from = at("2026-10-01T00:00:00+09:00");
        OffsetDateTime to = at("2026-10-08T00:00:00+09:00");
        assertThat(schedules.findOverlapping(userId, from, to)).isEmpty();

        overrides.write(
                daily.id(),
                userId,
                LocalDate.of(2026, 9, 30),
                (schedule, current) -> Optional.of(OccurrenceOverride.of(
                        LocalDate.of(2026, 9, 30),
                        at("2026-10-02T10:00:00+09:00"),
                        at("2026-10-02T11:00:00+09:00"),
                        false,
                        null,
                        null)));

        assertThat(schedules.findOverlapping(userId, from, to))
                .extracting(Schedule::id)
                .containsExactly(daily.id());
    }

    /** 예외를 쓰면 부모 일정의 버전과 고친 때가 오른다. 같은 값을 다시 쓰면 아무것도 바뀌지 않는다. */
    @Test
    void writingBumpsTheSeriesVersionUnlessNothingChanged() {
        Schedule weekly = schedules.save(weeklyMeeting(List.of()));
        jdbc.update("UPDATE schedules SET updated_at = '2000-01-01T00:00:00Z' WHERE id = ?", weekly.id());
        long before = versionOf(weekly.id());
        OccurrenceOverride cancelled = OccurrenceOverride.cancelled(LocalDate.of(2026, 9, 28));

        overrides.write(weekly.id(), userId, cancelled.date(), (schedule, current) -> Optional.of(cancelled));
        overrides.write(weekly.id(), userId, cancelled.date(), (schedule, current) -> Optional.of(cancelled));

        assertThat(versionOf(weekly.id())).isEqualTo(before + 1);
        assertThat(jdbc.queryForObject(
                        "SELECT updated_at FROM schedules WHERE id = ?", OffsetDateTime.class, weekly.id()))
                .isAfter(at("2026-01-01T00:00:00Z"));
    }

    /**
     * 회차 예외를 쓰는 사이 계열이 먼저 고쳐지면 예외 쓰기가 진다(낙관적 잠금 실패, 409). 둘을 버전 하나로 줄 세우지 않으면
     * 계열 정리가 못 본 예외가 새 규칙의 고아로 남는다.
     */
    @Test
    void loseToASeriesEditThatLandedInBetween() {
        Schedule weekly = schedules.save(weeklyMeeting(List.of()));

        assertThatThrownBy(
                        () -> overrides.write(weekly.id(), userId, LocalDate.of(2026, 9, 28), (schedule, current) -> {
                            CompletableFuture.runAsync(() -> schedules.update(
                                            weekly.id(),
                                            userId,
                                            series -> series.applying(new ScheduleUpdate(
                                                    "제목만", null, null, null, null, null, null, null, null))))
                                    .orTimeout(30, TimeUnit.SECONDS)
                                    .join();
                            return Optional.of(OccurrenceOverride.cancelled(LocalDate.of(2026, 9, 28)));
                        }))
                .isInstanceOf(OptimisticLockingFailureException.class);
        assertThat(overrides.of(weekly.id()).isEmpty()).as("진 쓰기는 되돌려진다").isTrue();
    }

    /** OVR-15. 월·수 계열을 수요일만으로 바꾸면 월요일 예외는 고아로 지워지고 수요일 예외는 남는다 — 저장과 같은 트랜잭션이다. */
    @Test
    void aSeriesEditDropsOverridesWhoseDateIsNoLongerAnOccurrence() {
        Schedule weekly = schedules.save(weeklyMeeting(List.of(1, 3)));
        OccurrenceOverride monday = OccurrenceOverride.cancelled(LocalDate.of(2026, 9, 28));
        OccurrenceOverride wednesday = OccurrenceOverride.of(
                LocalDate.of(2026, 9, 30),
                at("2026-09-30T14:00:00+09:00"),
                at("2026-09-30T15:00:00+09:00"),
                false,
                null,
                null);
        overrides.write(weekly.id(), userId, monday.date(), (schedule, current) -> Optional.of(monday));
        overrides.write(weekly.id(), userId, wednesday.date(), (schedule, current) -> Optional.of(wednesday));

        schedules.update(weekly.id(), userId, series -> series.applying(weekdays(List.of(3))));

        assertThat(overrides.of(weekly.id()).all())
                .extracting(OccurrenceOverride::date)
                .containsExactly(wednesday.date());
    }

    /**
     * 월·수 계열을 이틀 미뤄 수·금으로 옮기면(시작과 요일을 함께, 결정 9) 예외도 이틀씩 따라간다 — 월요일 지움은 수요일, 수요일 옮김은
     * 금요일 키로. 수요일 키는 지울 것과 새로 쓸 것이 겹치는 자리다.
     */
    @Test
    void aSeriesDayShiftCarriesOverridesAlong() {
        Schedule weekly = schedules.save(weeklyMeeting(List.of(1, 3)));
        OccurrenceOverride monday = OccurrenceOverride.cancelled(LocalDate.of(2026, 9, 28));
        OccurrenceOverride wednesday = OccurrenceOverride.of(
                LocalDate.of(2026, 9, 30),
                at("2026-09-30T14:00:00+09:00"),
                at("2026-09-30T15:00:00+09:00"),
                false,
                null,
                null);
        overrides.write(weekly.id(), userId, monday.date(), (schedule, current) -> Optional.of(monday));
        overrides.write(weekly.id(), userId, wednesday.date(), (schedule, current) -> Optional.of(wednesday));

        schedules.update(
                weekly.id(),
                userId,
                series -> series.applying(new ScheduleUpdate(
                        null,
                        null,
                        at("2026-09-23T10:00:00+09:00"),
                        at("2026-09-23T11:00:00+09:00"),
                        null,
                        null,
                        null,
                        null,
                        null,
                        false,
                        null,
                        null,
                        List.of(3, 5),
                        null,
                        false,
                        null,
                        false)));

        List<OccurrenceOverride> after = overrides.of(weekly.id()).all();
        assertThat(after)
                .extracting(OccurrenceOverride::date)
                .containsExactly(LocalDate.of(2026, 9, 30), LocalDate.of(2026, 10, 2));
        assertThat(after.get(0).cancelled()).isTrue();
        assertThat(after.get(1).startAt()).isEqualTo(at("2026-10-02T14:00:00+09:00"));
    }

    /**
     * OVR-17, 저장 길. 종류 성격을 바꾸며 반복을 끄는 길(ScheduleCategoryTypeChangePlan)은 수정이 아니라 저장을 부른다 — 그
     * 길도 예외를 정리한다.
     */
    @Test
    void savingASeriesWithoutRecurrenceDropsEveryOverride() {
        Schedule weekly = schedules.save(weeklyMeeting(List.of()));
        OccurrenceOverride cancelled = OccurrenceOverride.cancelled(LocalDate.of(2026, 9, 28));
        overrides.write(weekly.id(), userId, cancelled.date(), (schedule, current) -> Optional.of(cancelled));

        schedules.save(schedules
                .findByIdAndUserId(weekly.id(), userId)
                .orElseThrow()
                .applying(new ScheduleUpdate(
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
                        ScheduleRecurrence.NONE,
                        null,
                        false)));

        assertThat(overrides.of(weekly.id()).isEmpty()).isTrue();
    }

    /** 옛 앱이 같은 값을 다시 실어 보내는 계열 저장은 예외를 건드리지 않는다. */
    @Test
    void aSeriesSaveWithTheSameRuleKeepsEveryOverride() {
        Schedule weekly = schedules.save(weeklyMeeting(List.of()));
        OccurrenceOverride cancelled = OccurrenceOverride.cancelled(LocalDate.of(2026, 9, 28));
        overrides.write(weekly.id(), userId, cancelled.date(), (schedule, current) -> Optional.of(cancelled));

        schedules.update(weekly.id(), userId, series -> series.applying(weekdays(List.of())));

        assertThat(overrides.of(weekly.id()).size()).isEqualTo(1);
    }

    /**
     * 기간을 말한 대상 찾기에서 지운 회차만 있는 날에는 계열이 걸리지 않고, 옮겨 온 회차가 있는 날에는 걸린다 —
     * "월요일 회의 취소"가 이미 지운 회차에 다시 걸리지 않게.
     */
    @Test
    void targetSearchFollowsOverrides() {
        Schedule weekly = schedules.save(weeklyMeeting(List.of()));
        overrides.write(
                weekly.id(),
                userId,
                LocalDate.of(2026, 9, 28),
                (schedule, current) -> Optional.of(OccurrenceOverride.cancelled(LocalDate.of(2026, 9, 28))));
        overrides.write(
                weekly.id(),
                userId,
                LocalDate.of(2026, 10, 5),
                (schedule, current) -> Optional.of(OccurrenceOverride.of(
                        LocalDate.of(2026, 10, 5),
                        at("2026-10-07T10:00:00+09:00"),
                        at("2026-10-07T11:00:00+09:00"),
                        false,
                        null,
                        null)));

        assertThat(targets(at("2026-09-28T00:00:00+09:00"), at("2026-09-29T00:00:00+09:00")))
                .isEmpty();
        assertThat(targets(at("2026-10-07T00:00:00+09:00"), at("2026-10-08T00:00:00+09:00")))
                .extracting(ScheduleTargetView::id)
                .containsExactly(weekly.id());
    }

    private List<ScheduleTargetView> targets(OffsetDateTime from, OffsetDateTime to) {
        return schedules.findTargetCandidates(
                userId,
                new ScheduleTargetQuery(from, to, null, null, from, 20, java.util.Set.of(), java.util.Set.of(), SEOUL));
    }

    private long versionOf(UUID scheduleId) {
        return jdbc.queryForObject("SELECT version FROM schedules WHERE id = ?", Long.class, scheduleId);
    }

    private Schedule weeklyMeeting(List<Integer> weekdays) {
        return Schedule.create(
                userId,
                new NewSchedule(
                        "주간 회의",
                        null,
                        at("2026-09-21T10:00:00+09:00"),
                        at("2026-09-21T11:00:00+09:00"),
                        false,
                        "Asia/Seoul",
                        "회의실 A",
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.WEEKLY,
                        null,
                        null,
                        weekdays));
    }

    private static ScheduleUpdate weekdays(List<Integer> weekdays) {
        return new ScheduleUpdate(
                null, null, null, null, null, null, null, null, null, false, null, null, weekdays, null, false, null,
                false);
    }

    private static OffsetDateTime at(String value) {
        return OffsetDateTime.parse(value);
    }
}
