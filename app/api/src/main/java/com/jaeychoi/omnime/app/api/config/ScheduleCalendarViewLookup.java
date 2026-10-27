package com.jaeychoi.omnime.app.api.config;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarEntry;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarViewAnswer;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarViewLookup;
import com.jaeychoi.omnime.domain.interpretation.view.ViewItem;
import com.jaeychoi.omnime.domain.interpretation.view.ViewKind;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.sharing.JoinedScheduleQueries;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMember;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleOccurrences;

import lombok.RequiredArgsConstructor;

/**
 * 대화의 "10월 6일 일정 뭐 있어?"가 보는 달력 — <b>앱의 달력 회차 목록({@code GET /v1/schedules/occurrences})과 같은 유스케이스
 * ({@link ListScheduleOccurrences})로 읽는다.</b> 같은 저장소({@code SchedulesWithJoined})를 받아 내 일정과 함께하는 일정(자리를
 * 가리지 않는다)이 들고, 반복은 회차로 펼치며 회차 예외(지운 회차는 없음, 옮긴 회차는 옮긴 시각)를 따른다. 그래서 대화의 답과 달력이
 * 어긋나지 않는다. 공휴일은 그 목록에 없으므로 여기에도 없다. {@code domain:interpretation}은 일정을 모르므로 둘을 함께 아는 여기서
 * 옮긴다.
 *
 * <p>달력 목록과 다른 것은 기간의 상한 하나다 — 그쪽은 92일, 보기는 {@value CalendarViewAnswer#MAX_RANGE_DAYS}일이다. 상한만 다른
 * 인스턴스를 받는다({@link #MAX_RANGE_DAYS}).
 *
 * <ul>
 *   <li><b>성격</b>은 보는 사람이 보는 종류의 것이다. 내 일정은 내 종류, 함께하는 일정은 소유자 종류({@link
 *       ScheduleMembers#ownerCategoryTypesOf}) — 함께하는 사람에게 가는 것이 그것뿐이다.
 *   <li><b>해냈는지</b>는 달력의 체크와 같은 완료 기록이다. 회차가 여럿인 일정은 그 회차의 원래 날짜에 기록이 있는지, 하나뿐인 일정은
 *       기록이 하나라도 있는지(대상 찾기가 "해낸 할 일"을 가르는 기준과 같다). 체크가 붙는 성격에서만 읽는다.
 *   <li><b>남기는 회차 날짜</b>는 회차가 여럿인 일정(반복 계열, 며칠째 기념일)에만 둔다 — 그 날짜로 나중에 옮긴 자리까지 찾아간다.
 * </ul>
 *
 * <p>한 번 부를 때의 조회 수는 줄 수와 무관하다. 회차 목록 하나(유스케이스 안에서 계열 예외는 한 번), 종류 한두 번, 완료 기록 한두
 * 번이다. 지금 모습({@link #current})은 소유한 일정 한 번, 남은 것이 있으면 멤버 표 한 번과 함께하는 일정 한 번, 계열 예외 한 번이다.
 */
@RequiredArgsConstructor
public final class ScheduleCalendarViewLookup implements CalendarViewLookup {

    /**
     * 보기가 쓰는 회차 목록의 상한. 찾는 기간은 날짜로 {@value CalendarViewAnswer#MAX_RANGE_DAYS}일이지만 유스케이스는 고정 길이(일×24시간)로
     * 재므로, 서머타임이 끝나 하루가 25시간인 날을 끼면 한 시간 넘친다 — 하루를 더 둔다.
     */
    public static final int MAX_RANGE_DAYS = CalendarViewAnswer.MAX_RANGE_DAYS + 1;

    private final ListScheduleOccurrences occurrences;
    private final ScheduleRepository schedules;
    private final ScheduleMembers members;
    private final JoinedScheduleQueries joined;
    private final ScheduleOccurrenceOverrides occurrenceOverrides;
    private final ScheduleCategoryRepository categories;
    private final ScheduleCompletions completions;
    private final UserTimezoneResolver timezones;

    @Override
    public List<CalendarEntry> within(UUID userId, OffsetDateTime from, OffsetDateTime to) {
        List<ScheduleOccurrence> found = occurrences.list(userId, from, to, timezones.timezoneOf(userId));
        Map<UUID, Schedule> series = new LinkedHashMap<>();
        found.forEach(occurrence -> series.putIfAbsent(occurrence.schedule().id(), occurrence.schedule()));
        Map<UUID, ViewKind> kinds = kindsOf(userId, series.values());
        Set<Key> completed = completedOf(found.stream()
                .filter(occurrence -> checkable(kinds.get(occurrence.schedule().id())))
                .map(occurrence -> keyOf(occurrence.schedule(), occurrence.originalDate()))
                .toList());
        return found.stream()
                .map(occurrence -> entryOf(occurrence, kinds, completed))
                .toList();
    }

    @Override
    public Map<ViewItem, CalendarEntry> current(UUID userId, Collection<ViewItem> items) {
        if (items.isEmpty()) {
            return Map.of();
        }
        ZoneId zone = timezones.timezoneOf(userId);
        Map<UUID, Schedule> byId = visibleTo(
                userId, items.stream().map(ViewItem::scheduleId).collect(Collectors.toCollection(LinkedHashSet::new)));
        List<UUID> seriesIds = byId.values().stream()
                .filter(schedule -> schedule.recurrence() != ScheduleRecurrence.NONE)
                .map(Schedule::id)
                .toList();
        Map<UUID, OccurrenceOverrides> overrides = seriesIds.isEmpty() ? Map.of() : occurrenceOverrides.of(seriesIds);
        Map<ViewItem, ScheduleOccurrence> current = new LinkedHashMap<>();
        for (ViewItem item : items) {
            Schedule schedule = byId.get(item.scheduleId());
            if (schedule != null) {
                occurrenceOf(schedule, item.occurrenceDate(), zone, overrides.get(schedule.id()))
                        .ifPresent(occurrence -> current.put(item, occurrence));
            }
        }
        Map<UUID, ViewKind> kinds = kindsOf(userId, byId.values());
        Set<Key> completed = completedOf(current.values().stream()
                .filter(occurrence -> checkable(kinds.get(occurrence.schedule().id())))
                .map(occurrence -> keyOf(occurrence.schedule(), occurrence.originalDate()))
                .toList());
        Map<ViewItem, CalendarEntry> drawn = new HashMap<>();
        current.forEach((item, occurrence) -> drawn.put(item, entryOf(occurrence, kinds, completed)));
        return drawn;
    }

    /**
     * 남긴 줄의 지금 회차. 날짜가 있으면 그 원래 날짜의 회차(옮겼으면 옮긴 자리, 지웠으면 없음)이고, 없으면 일정 자신이다. 줄을 남긴 뒤
     * 반복을 없앴거나 규칙이 바뀌어 그 날짜가 회차가 아니게 됐으면 없다.
     */
    private static Optional<ScheduleOccurrence> occurrenceOf(
            Schedule schedule, LocalDate occurrenceDate, ZoneId zone, OccurrenceOverrides overrides) {
        if (schedule.startAt() == null) {
            return Optional.empty();
        }
        if (occurrenceDate != null) {
            return ScheduleOccurrences.of(schedule, zone, overrides).occurrenceOn(occurrenceDate);
        }
        OffsetDateTime end = schedule.endAt() == null ? schedule.startAt() : schedule.endAt();
        return Optional.of(new ScheduleOccurrence(
                schedule,
                schedule.startAt(),
                end,
                schedule.startAt().atZoneSameInstant(zone).toLocalDate()));
    }

    private static CalendarEntry entryOf(ScheduleOccurrence occurrence, Map<UUID, ViewKind> kinds, Set<Key> completed) {
        Schedule schedule = occurrence.schedule();
        ViewKind kind = kinds.get(schedule.id());
        Key key = keyOf(schedule, occurrence.originalDate());
        return new CalendarEntry(
                schedule.id(),
                key.occurrenceDate(),
                occurrence.title(),
                occurrence.startAt(),
                // 끝이 없는 일정은 끝이 없다고 준다. 회차의 끝은 그때 시작과 같게 채워져 있다. 옮긴 회차는 제 끝이 있다.
                schedule.endAt() == null && !occurrence.moved() ? null : occurrence.endAt(),
                occurrence.allDay(),
                kind,
                schedule.recurrence() != ScheduleRecurrence.NONE,
                checkable(kind) && completed.contains(key));
    }

    /** 부른 사람이 볼 수 있는 일정 — 소유한 것, 그리고 함께하는 것(그 사람의 모습으로). */
    private Map<UUID, Schedule> visibleTo(UUID userId, Collection<UUID> scheduleIds) {
        Map<UUID, Schedule> byId = new HashMap<>(schedules.findAllByIdInAndUserId(scheduleIds, userId).stream()
                .collect(Collectors.toMap(Schedule::id, Function.identity())));
        Set<UUID> rest =
                scheduleIds.stream().filter(id -> !byId.containsKey(id)).collect(Collectors.toSet());
        if (rest.isEmpty()) {
            return byId;
        }
        Map<UUID, ScheduleMember> joining = members.joinedBy(userId).stream()
                .filter(member -> rest.contains(member.scheduleId()))
                .collect(Collectors.toMap(ScheduleMember::scheduleId, Function.identity()));
        if (!joining.isEmpty()) {
            joined.findAllByIdIn(joining.keySet())
                    .forEach(theirs ->
                            byId.put(theirs.id(), joining.get(theirs.id()).sees(theirs)));
        }
        return byId;
    }

    /** 일정마다 보는 사람이 보는 종류의 성격. 종류가 없는 일정은 결과에 없다. */
    private Map<UUID, ViewKind> kindsOf(UUID userId, Collection<Schedule> found) {
        Map<UUID, ViewKind> kinds = new HashMap<>();
        List<Schedule> own = found.stream()
                .filter(schedule -> schedule.userId().equals(userId))
                .toList();
        if (own.stream().anyMatch(schedule -> schedule.categoryId() != null)) {
            Map<UUID, ViewKind> byCategory = categories.findAllByUserId(userId).stream()
                    .collect(Collectors.toMap(
                            ScheduleCategory::id,
                            category -> ViewKind.valueOf(category.type().name())));
            own.stream()
                    .filter(schedule -> schedule.categoryId() != null && byCategory.containsKey(schedule.categoryId()))
                    .forEach(schedule -> kinds.put(schedule.id(), byCategory.get(schedule.categoryId())));
        }
        // 남의 일정과 종류가 없는 내 일정(모임 일정은 성격이 일정에 적혀 있다)은 일정의 성격으로 본다.
        List<UUID> shared = found.stream()
                .filter(schedule -> !schedule.userId().equals(userId) || schedule.categoryId() == null)
                .map(Schedule::id)
                .toList();
        if (!shared.isEmpty()) {
            members.ownerCategoryTypesOf(shared).forEach((id, type) -> kinds.put(id, ViewKind.valueOf(type)));
        }
        return kinds;
    }

    /**
     * 완료 기록. 회차가 여럿인 일정은 원래 날짜의 기록을 날짜 범위 한 번으로, 하나뿐인 일정은 기록이 있는지를 한 번으로 읽는다.
     */
    private Set<Key> completedOf(List<Key> keys) {
        List<Key> dated =
                keys.stream().filter(key -> key.occurrenceDate() != null).toList();
        Set<UUID> single = keys.stream()
                .filter(key -> key.occurrenceDate() == null)
                .map(Key::scheduleId)
                .collect(Collectors.toSet());
        Set<Key> done = new HashSet<>();
        if (!dated.isEmpty()) {
            LocalDate first = dated.stream()
                    .map(Key::occurrenceDate)
                    .min(LocalDate::compareTo)
                    .orElseThrow();
            LocalDate last = dated.stream()
                    .map(Key::occurrenceDate)
                    .max(LocalDate::compareTo)
                    .orElseThrow();
            Set<UUID> ids = dated.stream().map(Key::scheduleId).collect(Collectors.toSet());
            completions
                    .datesIn(ids, first, last)
                    .forEach((id, dates) -> dates.forEach(date -> done.add(new Key(id, date))));
        }
        if (!single.isEmpty()) {
            completions.completedAmong(single).forEach(id -> done.add(new Key(id, null)));
        }
        return done;
    }

    private static Key keyOf(Schedule schedule, LocalDate originalDate) {
        return new Key(schedule.id(), hasSeveral(schedule) ? originalDate : null);
    }

    /** 회차가 여럿인 일정 — 반복 계열이거나 며칠째 기념일. 남기는 줄이 회차 날짜를 든다. */
    private static boolean hasSeveral(Schedule schedule) {
        return schedule.recurrence() != ScheduleRecurrence.NONE
                || !schedule.milestoneDays().isEmpty();
    }

    private static boolean checkable(ViewKind kind) {
        return kind != null && kind.checkable();
    }

    /** 완료 기록의 열쇠 — 일정과, 회차가 여럿이면 그 원래 날짜. */
    private record Key(UUID scheduleId, LocalDate occurrenceDate) {}
}
