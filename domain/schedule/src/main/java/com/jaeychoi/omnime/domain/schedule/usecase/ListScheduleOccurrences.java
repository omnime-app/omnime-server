package com.jaeychoi.omnime.domain.schedule.usecase;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleRangeException;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleRangeTooLargeException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

/**
 * 기간 {@code [from, to)}에 <b>실제로 있는 회차</b>들. "이번 주에 무슨 일정이 있어?"에 답하는 조회다.
 *
 * <p>{@link ListSchedulesInRange}와 다른 점은 회차로 펼친다는 것이다. 그쪽은 달력이 스스로 펼치도록 계열 행을
 * 한 번씩 내려보내고 — 월요일에만 도는 회의도 수요일 하루짜리 기간에 걸린다 — 이쪽은 그 기간에 회차가 있는 것만,
 * 회차마다 한 줄씩 돌려준다. 여러 날에 걸친 회차는 기간과 겹치면 든다.
 *
 * <p>날은 <b>사용자 시간대</b>에서 센다. 규칙은 {@link ScheduleOccurrences}에 있고 앱의 달력과 같다.
 *
 * <p>기간은 설정({@code schedule.occurrences.max-range-days}, 기본 {@value #DEFAULT_MAX_RANGE_DAYS}일)까지다.
 * 회차를 펼치는 일은 날마다 짚는 것이라 기간이 곧 비용이다. 처음엔 달력 한 달치(62일)였는데 위젯이 77일을,
 * 아이폰 캘린더 동기화 창이 92일을 한 번에 본다 — 가장 넓은 쓰임에 맞춘다.
 */
public class ListScheduleOccurrences {

    static final int DEFAULT_MAX_RANGE_DAYS = 92;

    private final ScheduleRepository schedules;
    private final int maxRangeDays;

    public ListScheduleOccurrences(ScheduleRepository schedules) {
        this(schedules, DEFAULT_MAX_RANGE_DAYS);
    }

    public ListScheduleOccurrences(ScheduleRepository schedules, int maxRangeDays) {
        if (maxRangeDays < 1) {
            throw new IllegalArgumentException("maxRangeDays must be positive");
        }
        this.schedules = schedules;
        this.maxRangeDays = maxRangeDays;
    }

    /** 회차 시작 순. 같은 시각이면 일정 id 순이다. */
    public List<ScheduleOccurrence> list(UUID userId, OffsetDateTime from, OffsetDateTime to, ZoneId zone) {
        if (!to.isAfter(from)) {
            throw new InvalidScheduleRangeException();
        }
        if (to.isAfter(from.plusDays(maxRangeDays))) {
            throw new ScheduleRangeTooLargeException(maxRangeDays);
        }
        Map<UUID, Schedule> candidates = new LinkedHashMap<>();
        schedules.findOverlapping(userId, from, to).forEach(schedule -> candidates.put(schedule.id(), schedule));
        // 며칠째 기념일의 회차는 첫날에서 한참 뒤라 겹침으로는 걸리지 않는다.
        schedules
                .findCountingDaysStartedBefore(userId, to)
                .forEach(schedule -> candidates.putIfAbsent(schedule.id(), schedule));
        return candidates.values().stream()
                .flatMap(schedule -> ScheduleOccurrences.of(schedule, zone).within(from, to).stream())
                .sorted(Comparator.comparing((ScheduleOccurrence occurrence) ->
                                occurrence.startAt().toInstant())
                        .thenComparing(occurrence -> occurrence.schedule().id()))
                .toList();
    }
}
