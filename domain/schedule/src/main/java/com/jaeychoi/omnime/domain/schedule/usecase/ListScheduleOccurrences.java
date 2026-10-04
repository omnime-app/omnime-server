package com.jaeychoi.omnime.domain.schedule.usecase;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleRangeException;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleRangeTooLargeException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;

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
 *
 * <p><b>상한은 달력 날이 아니라 고정 길이다 — 92×24시간.</b> {@code to}가 {@code from.plusDays(92)}보다 뒤면 거절하는데,
 * {@code from}은 오프셋이 박힌 {@code OffsetDateTime}이라 서머타임을 모르고 정확히 92×24시간을 더한다. 그래서
 * 서머타임이 끝나는(하루가 25시간인) 날을 낀 "92일치 자정~자정"은 1시간 넘쳐 거절될 수 있다 — 앱은 그 창을 92×24시간
 * 이하로 나눠 부른다. 끝은 포함한다({@code to == from + 92×24h}는 받는다).
 */
public class ListScheduleOccurrences {

    static final int DEFAULT_MAX_RANGE_DAYS = 92;

    private final ScheduleRepository schedules;
    private final ScheduleOccurrenceOverrides overrides;
    private final int maxRangeDays;
    /** 모임 일정의 회차별 빠짐 — 빠진 사람에게만 그 회차가 지운 회차로 보인다. */
    private final TeamScheduleRecords teamRecords;

    public ListScheduleOccurrences(ScheduleRepository schedules, ScheduleOccurrenceOverrides overrides) {
        this(schedules, overrides, DEFAULT_MAX_RANGE_DAYS);
    }

    public ListScheduleOccurrences(
            ScheduleRepository schedules, ScheduleOccurrenceOverrides overrides, int maxRangeDays) {
        this(schedules, overrides, maxRangeDays, TeamScheduleRecords.NONE);
    }

    public ListScheduleOccurrences(
            ScheduleRepository schedules,
            ScheduleOccurrenceOverrides overrides,
            int maxRangeDays,
            TeamScheduleRecords teamRecords) {
        if (maxRangeDays < 1) {
            throw new IllegalArgumentException("maxRangeDays must be positive");
        }
        this.schedules = schedules;
        this.overrides = overrides;
        this.maxRangeDays = maxRangeDays;
        this.teamRecords = teamRecords;
    }

    /**
     * 회차 시작 순. 같은 시각이면 일정 id 순, 그다음 원래 날짜 순이다.
     *
     * <p><b>회차 예외를 따른다.</b> 이 사람이 빠진 모임 일정 회차도 지운 회차로 본다. 지운 회차는 없고, 옮긴 회차는 새 시각에 있다 — 기간 밖 계열에서 기간 안으로 옮겨 온
     * 회차도 든다(계열을 고르는 조회가 그 계열을 데려온다). 예외는 고른 계열들의 것을 조회 하나로 읽는다.
     */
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
        Map<UUID, OccurrenceOverrides> exceptions = overridesOf(userId, candidates.values());
        return candidates.values().stream()
                .flatMap(schedule -> ScheduleOccurrences.of(
                        schedule, zone, exceptions.getOrDefault(schedule.id(), OccurrenceOverrides.none()))
                        .within(from, to)
                        .stream())
                .sorted(Comparator.comparing((ScheduleOccurrence occurrence) ->
                                occurrence.startAt().toInstant())
                        .thenComparing(occurrence -> occurrence.schedule().id())
                        .thenComparing(ScheduleOccurrence::originalDate))
                .toList();
    }

    /**
     * 계열들의 회차 예외 전부(기간과 상관없이). 목록({@code /range})과 상세가 같은 재료를 실어야 앱 동기화의 해시가 흔들리지
     * 않는다. 반복하지 않는 일정은 예외가 없으니 묻지 않는다.
     */
    public Map<UUID, OccurrenceOverrides> overridesOf(Collection<Schedule> found) {
        return overridesOf(recurringIds(found));
    }

    /**
     * {@link #overridesOf(Collection)}에 <b>이 사람이 빠진 회차</b>를 지운 회차로 얹은 것 — 그 사람에게 내려가는 목록·상세가 쓴다. 모임
     * 일정의 회차별 빠짐은 그 사람에게만 취소로 보이고 다른 사람에게는 그대로다(설계 4절). 앱은 지금처럼 계열과 회차 예외로 펼치기만
     * 하면 된다. 빠진 회차에 다른 예외(옮김·이름)가 있었으면 지움이 덮는다.
     */
    public Map<UUID, OccurrenceOverrides> overridesOf(UUID viewer, Collection<Schedule> found) {
        List<UUID> recurring = recurringIds(found);
        Map<UUID, OccurrenceOverrides> base = overridesOf(recurring);
        if (recurring.isEmpty()) {
            return base;
        }
        Map<UUID, Set<LocalDate>> skipped = teamRecords.skipsOf(recurring, viewer);
        if (skipped.isEmpty()) {
            return base;
        }
        Map<UUID, OccurrenceOverrides> merged = new HashMap<>(base);
        skipped.forEach((scheduleId, dates) -> {
            OccurrenceOverrides current = merged.getOrDefault(scheduleId, OccurrenceOverrides.none());
            for (LocalDate date : dates) {
                current = current.replacing(date, Optional.of(OccurrenceOverride.cancelled(date)));
            }
            merged.put(scheduleId, current);
        });
        return merged;
    }

    /**
     * 날짜를 말하지 않은 화면이 보는 "지금 회차"의 원래 날짜 — 오늘(사용자 시간대)을 포함해 그 뒤로 시작하는 첫 회차.
     * 반복 일정의 하위 작업 체크를 그릴 회차다({@link ScheduleOccurrenceOverrides#currentKey}).
     */
    public LocalDate currentKey(Schedule schedule, ZoneId zone, LocalDate today) {
        return overrides.currentKey(schedule, zone, today);
    }

    private Map<UUID, OccurrenceOverrides> overridesOf(List<UUID> recurringIds) {
        return recurringIds.isEmpty() ? Map.of() : overrides.of(recurringIds);
    }

    private static List<UUID> recurringIds(Collection<Schedule> found) {
        return found.stream()
                .filter(schedule -> schedule.recurrence() != ScheduleRecurrence.NONE)
                .map(Schedule::id)
                .toList();
    }
}
