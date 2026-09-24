package com.jaeychoi.omnime.domain.schedule.occurrence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.port.InMemoryScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/** "이 일정부터 앞으로 전부" — 계열을 그날에서 둘로 쪼개는 계획. 쓰는 일은 대역이 실제 어댑터와 같은 차례로 흉내 낸다. */
class SplitScheduleSeriesTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final UUID USER = UUID.randomUUID();
    private static final UUID CHALLENGE = UUID.randomUUID();
    private static final LocalDate OCT_5 = LocalDate.of(2026, 10, 5);

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);
    private final InMemoryScheduleCompletions completions = new InMemoryScheduleCompletions();
    private final InMemoryScheduleSeriesSplits splits =
            new InMemoryScheduleSeriesSplits(schedules, overrides, completions, SEOUL);
    private final SplitScheduleSeries split = new SplitScheduleSeries(
            schedules,
            overrides,
            splits,
            InMemoryScheduleCategoryOwnership.allowingAll(),
            (userId, categoryId) -> CHALLENGE.equals(categoryId));

    /**
     * 옛 계열은 전날에 끝나고(그날 0시 − 1초), 새 계열은 그날의 원래 회차 시각에서 시작해 같은 규칙으로 돈다. 본문 값이
     * 새 계열에 얹힌다. 해석 링크와 외부 캘린더 짝은 새 계열로 가지 않는다.
     */
    @Test
    void endsTheSeriesTheDayBeforeAndContinuesWithTheEdit() {
        Schedule weekly = schedules.given(fromInterpretation());

        ScheduleSeriesSplits.Split result = split.split(USER, weekly.id(), OCT_5, retitled("주간 회의 (새 팀)"), SEOUL);

        Schedule previous = result.previous().orElseThrow();
        Schedule next = result.next();
        assertThat(previous.id()).isEqualTo(weekly.id());
        assertThat(previous.recurrenceEndAt()).isEqualTo(at("2026-10-04T23:59:59+09:00"));
        assertThat(previous.title()).isEqualTo("주간 회의");
        assertThat(next.id()).isNotEqualTo(weekly.id());
        assertThat(next.startAt().toInstant())
                .isEqualTo(at("2026-10-05T10:00:00+09:00").toInstant());
        assertThat(next.endAt().toInstant())
                .isEqualTo(at("2026-10-05T11:00:00+09:00").toInstant());
        assertThat(next.title()).isEqualTo("주간 회의 (새 팀)");
        assertThat(next.recurrence()).isEqualTo(ScheduleRecurrence.WEEKLY);
        assertThat(next.location()).isEqualTo("회의실 A");
        assertThat(next.reminderMinutesBeforeList()).containsExactly(10);
        assertThat(next.origin()).isEqualTo(weekly.origin());
        assertThat(next.interpretationId()).isNull();
        assertThat(next.externalCalendar().isPresent()).isFalse();
        assertThat(ScheduleOccurrences.of(previous, SEOUL).occursOn(LocalDate.of(2026, 9, 28)))
                .isTrue();
        assertThat(ScheduleOccurrences.of(previous, SEOUL).occursOn(OCT_5)).isFalse();
        assertThat(ScheduleOccurrences.of(next, SEOUL).occursOn(OCT_5)).isTrue();
    }

    /** 그날이거나 뒤인 회차 예외·완료 기록은 새 계열로, 앞선 것은 옛 계열에 남는다. */
    @Test
    void carriesTheOverridesAndCompletionsFromThatDayOn() {
        Schedule weekly = schedules.given(fromInterpretation());
        overrides.given(weekly.id(), OccurrenceOverride.cancelled(LocalDate.of(2026, 9, 28)));
        overrides.given(weekly.id(), OccurrenceOverride.cancelled(LocalDate.of(2026, 10, 12)));
        completions.complete(weekly.id(), LocalDate.of(2026, 9, 21), Instant.EPOCH);
        completions.complete(weekly.id(), OCT_5, Instant.EPOCH);

        ScheduleSeriesSplits.Split result = split.split(USER, weekly.id(), OCT_5, retitled(null), SEOUL);

        assertThat(overrides.of(weekly.id()).all())
                .extracting(OccurrenceOverride::date)
                .containsExactly(LocalDate.of(2026, 9, 28));
        assertThat(overrides.of(result.next().id()).all())
                .extracting(OccurrenceOverride::date)
                .containsExactly(LocalDate.of(2026, 10, 12));
        assertThat(completions.datesSince(weekly.id(), LocalDate.of(2026, 1, 1)))
                .containsExactly(LocalDate.of(2026, 9, 21));
        assertThat(completions.datesSince(result.next().id(), LocalDate.of(2026, 1, 1)))
                .containsExactly(OCT_5);
    }

    /** 첫 회차에서 쪼개면 "모든 회차"와 같다 — 쪼개지 않고 계열을 고친다. */
    @Test
    void editsTheWholeSeriesWhenTheDayIsItsFirstOccurrence() {
        Schedule weekly = schedules.given(fromInterpretation());

        ScheduleSeriesSplits.Split result =
                split.split(USER, weekly.id(), LocalDate.of(2026, 9, 21), retitled("새 이름"), SEOUL);

        assertThat(result.previous()).isEmpty();
        assertThat(result.next().id()).isEqualTo(weekly.id());
        assertThat(result.next().title()).isEqualTo("새 이름");
        assertThat(splits.lastPlan()).isNull();
    }

    /** 두 번째 같은 요청은 옛 계열이 이미 전날에 끝나 그날이 회차가 아니므로 404다 — 새 계열이 두 벌 생기지 않는다. */
    @Test
    void aRepeatedSplitFindsNoOccurrence() {
        Schedule weekly = schedules.given(fromInterpretation());
        split.split(USER, weekly.id(), OCT_5, retitled(null), SEOUL);

        assertThatThrownBy(() -> split.split(USER, weekly.id(), OCT_5, retitled(null), SEOUL))
                .isInstanceOf(OccurrenceNotFoundException.class);
    }

    /** Q-B. 챌린지·기념일 종류와 처음 해를 적은 매년 계열은 쪼개지 않는다. */
    @Test
    void refusesChallengesAndAnniversaries() {
        Schedule challenge =
                schedules.given(Schedule.create(USER, weeklyInput(CHALLENGE, ScheduleRecurrence.WEEKLY, null)));
        Schedule birthday = schedules.given(Schedule.create(USER, weeklyInput(null, ScheduleRecurrence.YEARLY, 1990)));

        assertThatThrownBy(() -> split.split(USER, challenge.id(), OCT_5, retitled(null), SEOUL))
                .isInstanceOf(SplitNotSupportedException.class);
        assertThatThrownBy(() -> split.split(USER, birthday.id(), LocalDate.of(2027, 9, 21), retitled(null), SEOUL))
                .isInstanceOf(SplitNotSupportedException.class);
    }

    @Test
    void refusesADayThatIsNotAnOccurrenceAndASeriesThatDoesNotRecur() {
        Schedule weekly = schedules.given(fromInterpretation());
        Schedule once = schedules.given(Schedule.create(USER, weeklyInput(null, ScheduleRecurrence.NONE, null)));

        assertThatThrownBy(() -> split.split(USER, weekly.id(), OCT_5.plusDays(1), retitled(null), SEOUL))
                .isInstanceOf(OccurrenceNotFoundException.class);
        assertThatThrownBy(() -> split.split(USER, once.id(), OCT_5, retitled(null), SEOUL))
                .isInstanceOf(ScheduleNotRecurringException.class);
    }

    private static Schedule fromInterpretation() {
        return Schedule.createFromInterpretation(
                USER,
                weeklyInput(null, ScheduleRecurrence.WEEKLY, null),
                UUID.randomUUID(),
                new ScheduleOrigin("kakao", "room-1", "팀 방", "message-1"));
    }

    private static NewSchedule weeklyInput(UUID categoryId, ScheduleRecurrence recurrence, Integer sinceYear) {
        return new NewSchedule(
                "주간 회의",
                null,
                at("2026-09-21T10:00:00+09:00"),
                at("2026-09-21T11:00:00+09:00"),
                false,
                "Asia/Seoul",
                "회의실 A",
                null,
                categoryId,
                List.of(10),
                recurrence,
                null,
                null,
                List.of(),
                sinceYear,
                List.of());
    }

    private static ScheduleUpdate retitled(String title) {
        return new ScheduleUpdate(title, null, null, null, null, null, null, null, List.of(10));
    }

    private static OffsetDateTime at(String value) {
        return OffsetDateTime.parse(value);
    }
}
