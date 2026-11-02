package com.jaeychoi.omnime.domain.schedule.occurrence;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.port.UnsplittableCategories;
import com.jaeychoi.omnime.support.common.UuidV7;

import lombok.RequiredArgsConstructor;

/**
 * "이 일정부터 앞으로 전부"(POST /v1/schedules/{id}/occurrences/{date}/split). 그날부터 새 계열로 쪼갠다 — 옛 계열은
 * 전날에 끝내고, 새 계열은 옛 계열의 칸을 복사한 위에 본문(PATCH와 같은 모양)을 얹는다.
 *
 * <p>새 계열로 복사하는 것: 제목·설명·장소·색·종류·시간대·알림·반복 규칙(요일 포함)·출처. <b>복사하지 않는 것</b>:
 * {@code interpretationId}("해석 → 일정" 조회가 1:1을 전제한다), 외부 캘린더 짝(옛 계열에 남는다 — 새 계열은 앱 동기화가
 * 새로 내보낸다). 날짜가 그날이거나 뒤인 회차 예외·완료 기록은 새 계열로 옮겨 가고, 앞선 것은 옛 계열에 남는다.
 *
 * <p>그날이 계열의 첫 회차면 쪼개지 않는다 — "모든 회차"와 같으므로 계열을 고친다. 두 번째 같은 요청은 옛 계열이 이미
 * 전날에 끝나 그날이 회차가 아니므로 404로 떨어진다(새 계열이 두 벌 생기지 않는다).
 *
 * <p>챌린지·기념일 종류와 처음 해를 적은 매년 기념일은 쪼개지 않는다({@link SplitNotSupportedException}).
 */
@RequiredArgsConstructor
public class SplitScheduleSeries {

    private final ScheduleRepository schedules;
    private final ScheduleOccurrenceOverrides overrides;
    private final ScheduleSeriesSplits splits;
    private final ScheduleCategoryOwnership categories;
    private final UnsplittableCategories unsplittable;

    public ScheduleSeriesSplits.Split split(
            UUID userId, UUID scheduleId, LocalDate date, ScheduleUpdate update, ZoneId zone) {
        if (update.categoryId() != null && !update.clearCategory()) {
            categories.requireOwned(userId, update.categoryId());
        }
        Schedule series = schedules
                .findByIdAndUserId(scheduleId, userId)
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
        ScheduleOccurrences occurrences = ScheduleOccurrences.of(series, zone, overrides.of(scheduleId));
        if (!series.isReadOnly()
                && series.recurrence() != ScheduleRecurrence.NONE
                && (series.anniversarySinceYear() != null
                        || (series.categoryId() != null && unsplittable.contains(userId, series.categoryId()))
                        || (series.categoryId() == null && unsplittable.containsTeamSchedule(series.id())))) {
            throw new SplitNotSupportedException(scheduleId);
        }
        occurrences.requireEditable(date);

        if (occurrences.firstKey().map(date::equals).orElse(true)) {
            Schedule updated = schedules
                    .update(scheduleId, userId, current -> current.applying(update))
                    .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
            return new ScheduleSeriesSplits.Split(Optional.empty(), updated).describing(series, date);
        }
        ScheduleOccurrence first = occurrences.original(date).orElseThrow();
        Schedule continued = continuing(series, first);
        Schedule next = continued.applying(update);
        Schedule ended = series.applying(endingBefore(date, zone));
        return splits.apply(new ScheduleSeriesSplits.SeriesSplit(series, ended, next, date))
                .describing(continued, date);
    }

    /** 옛 계열의 칸을 복사한 새 계열. 첫 회차는 그날의 원래 회차 시각이고 길이는 같다. */
    private static Schedule continuing(Schedule series, ScheduleOccurrence first) {
        return new Schedule(
                        UuidV7.generate(),
                        series.userId(),
                        series.title(),
                        series.description(),
                        first.startAt(),
                        series.endAt() == null ? null : first.endAt(),
                        series.allDay(),
                        series.timezone(),
                        series.location(),
                        series.color(),
                        series.categoryId(),
                        series.source(),
                        series.readOnly(),
                        null,
                        series.origin(),
                        ExternalCalendarLink.none(),
                        series.reminderMinutesBeforeList(),
                        series.recurrence(),
                        series.recurrenceEndAt(),
                        series.recurrenceWeekdays(),
                        series.anniversarySinceYear(),
                        series.milestoneDays())
                .withLunar(
                        series.lunar() == null
                                ? null
                                : series.lunar()
                                        .continuingFrom(
                                                first.startAt()
                                                        .atZoneSameInstant(series.timezone())
                                                        .toLocalDate(),
                                                series.recurrence()));
    }

    /** 끝을 그날 0시(사용자 시간대) 1초 전으로. 끝 판정이 날 단위라 전날까지 돈다. */
    private static ScheduleUpdate endingBefore(LocalDate date, ZoneId zone) {
        OffsetDateTime end = date.atStartOfDay(zone).minusSeconds(1).toOffsetDateTime();
        return new ScheduleUpdate(null, null, null, null, null, null, null, null, null, false, null, null, end, false);
    }
}
