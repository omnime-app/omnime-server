package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewSchedule;

import lombok.RequiredArgsConstructor;

/**
 * 반복 일정의 한 회차를 바꾸거나 지우기 전에 <b>말한 날과 회차가 맞는지</b> 서버가 먼저 본다(2026-11-07 사용자: "날짜가 아예 안 맞는 걸
 * 제안하잖아"). 지시문의 "반복이면 회차 날짜를 준다"만으로는 막히지 않았다 — 아침 수영이 끝난 10:31에 "오늘 수영 내일로"를 날짜 없이
 * 부르자 회차 고르기가 "지금 이후 첫 회차"인 목요일을 잡았고, 날짜를 주어도 그날 회차가 없으면 그 뒤 첫 회차로 넘어갔다
 * ({@link ScheduleOccurrences#pointedBy}).
 *
 * <ul>
 *   <li>회차 날짜를 주었는데 그날 회차가 없다 → {@value #OCCURRENCE_NOT_ON_DAY}. 다른 날 회차로 넘어가지 않는다.
 *   <li>날짜를 주지 않았고 오늘 회차가 모두 끝났다 → {@value #OCCURRENCE_PASSED}. 오늘 것을 옮길지 다음 회차를 옮길지 사람이 정한다.
 *   <li>날짜를 주었고 그 회차가 이미 끝났다 → 카드로 묻는다(바로 하지 않는다). 지난 회차를 옮기는 일은 있을 수 있다("놓친 수영을 내일로").
 *   <li>회차를 옮길 날에 같은 반복의 다른 회차가 이미 있다 → {@value #SERIES_ALREADY_ON_DAY}. 한 날에 같은 일정이 둘이 된다.
 * </ul>
 *
 * <p>되돌려 주는 까닭에는 오늘·다음 회차의 날을 싣는다 — 모델이 "오늘 7시 수영은 이미 지났어요. 다음 회차(11월 5일)를 옮길까요?"처럼
 * 물을 거리다. 반복이 아니거나 계열 전체를 고르면 보지 않는다.
 */
@RequiredArgsConstructor
public final class OccurrenceCheck {
    /** 말한 날에 그 반복 일정의 회차가 없다. */
    static final String OCCURRENCE_NOT_ON_DAY = "OCCURRENCE_NOT_ON_DAY";

    /** 날을 말하지 않았고 오늘 회차는 이미 끝났다. */
    static final String OCCURRENCE_PASSED = "OCCURRENCE_PASSED";

    /** 회차를 옮길 날에 같은 반복의 다른 회차가 이미 있다. */
    static final String SERIES_ALREADY_ON_DAY = "SERIES_ALREADY_ON_DAY";

    private final ViewSchedule viewSchedule;
    private final ScheduleOccurrenceOverrides overrides;
    private final Clock clock;

    /**
     * @param occurrence 모델이 준 회차 날짜
     * @param movesTo 회차를 옮길 날(바꾸기만). 지우기·날을 옮기지 않는 바꾸기는 비어 있다
     * @return 제안하지 않을 까닭. 비었으면 지나간다
     */
    Optional<ToolOutput> refusal(
            ToolContext context,
            UUID scheduleId,
            Optional<LocalDate> occurrence,
            boolean wholeSeries,
            Optional<LocalDate> movesTo,
            ZoneId zone) {
        if (wholeSeries) {
            return Optional.empty();
        }
        Optional<ScheduleOccurrences> series = seriesOf(context.principal().userId(), scheduleId, zone);
        if (series.isEmpty()) {
            return Optional.empty();
        }
        ScheduleOccurrences occurrences = series.get();
        OffsetDateTime now = OffsetDateTime.now(clock.withZone(zone));
        LocalDate today = now.toLocalDate();
        Optional<ScheduleOccurrence> pointed;
        if (occurrence.isPresent()) {
            List<ScheduleOccurrence> onDay = startingOn(occurrences, occurrence.get(), zone);
            if (onDay.isEmpty()) {
                return Optional.of(refused(OCCURRENCE_NOT_ON_DAY, occurrence.get(), occurrences, now, zone));
            }
            pointed = Optional.of(onDay.get(0));
            if (!onDay.get(0).endAt().isAfter(now)) {
                // 지난 회차를 가리켰다 — 할 수는 있지만 바로 하지 않고 카드로 묻는다.
                context.taint().markGuessed();
            }
        } else {
            List<ScheduleOccurrence> onToday = startingOn(occurrences, today, zone);
            if (!onToday.isEmpty()
                    && onToday.stream().noneMatch(each -> each.endAt().isAfter(now))) {
                return Optional.of(refused(OCCURRENCE_PASSED, today, occurrences, now, zone));
            }
            pointed = occurrences.pointedBy(now, null);
        }
        if (movesTo.isPresent() && pointed.isPresent()) {
            LocalDate target = pointed.get().originalDate();
            boolean taken = startingOn(occurrences, movesTo.get(), zone).stream()
                    .anyMatch(other -> !other.originalDate().equals(target));
            if (taken) {
                return Optional.of(ToolOutput.note(
                        "not_proposed",
                        Map.of(
                                "reason",
                                SERIES_ALREADY_ON_DAY,
                                "day",
                                movesTo.get().toString())));
            }
        }
        return Optional.empty();
    }

    private Optional<ScheduleOccurrences> seriesOf(UUID userId, UUID scheduleId, ZoneId zone) {
        Schedule schedule;
        try {
            schedule = viewSchedule.view(userId, scheduleId).schedule();
        } catch (ScheduleNotFoundException hidden) {
            return Optional.empty();
        }
        if (schedule.recurrence() == null || schedule.recurrence() == ScheduleRecurrence.NONE) {
            return Optional.empty();
        }
        return Optional.of(ScheduleOccurrences.of(schedule, zone, overrides.of(scheduleId)));
    }

    /** 그날 <b>시작하는</b> 회차들 — 옮겨 온 회차는 새 날로 센다. 앞날에서 넘어온 여러 날 회차는 그날 것이 아니다. */
    private static List<ScheduleOccurrence> startingOn(ScheduleOccurrences occurrences, LocalDate day, ZoneId zone) {
        OffsetDateTime from = day.atStartOfDay(zone).toOffsetDateTime();
        OffsetDateTime to = day.plusDays(1).atStartOfDay(zone).toOffsetDateTime();
        return occurrences.within(from, to).stream()
                .filter(each -> !each.startAt().isBefore(from))
                .toList();
    }

    /** 까닭과 함께 물을 거리 — 말한 날, 그날 회차의 시각(지났으면), 그 뒤 다음 회차의 날. */
    private static ToolOutput refused(
            String reason, LocalDate said, ScheduleOccurrences occurrences, OffsetDateTime now, ZoneId zone) {
        Map<String, Object> why = new LinkedHashMap<>();
        why.put("reason", reason);
        why.put("day", said.toString());
        startingOn(occurrences, said, zone).stream()
                .findFirst()
                .ifPresent(passed -> why.put(
                        "that_day_starts", passed.startAt().toLocalTime().toString()));
        OffsetDateTime after = said.plusDays(1).atStartOfDay(zone).toOffsetDateTime();
        occurrences
                .firstWithin(after.isAfter(now) ? after : now, null)
                .ifPresent(next ->
                        why.put("next_occurrence", next.startAt().toLocalDate().toString()));
        return ToolOutput.note("not_proposed", why);
    }
}
