package com.jaeychoi.omnime.domain.schedule.shift;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.InvalidTimezoneException;
import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.usecase.SaveNewSchedules;

/**
 * 근무 여러 날을 한 번에 만든다({@code POST /v1/categories/{id}/shift-schedules}, 개인 근무 서버 설계 5-2). 날마다 평범한 개인 일정
 * 하나이고, 고른 시간대의 약칭·이름·색을 값으로 복사해 둔다. 하루 만들기도 이것을 날 하나로 부른다.
 *
 * <p><b>앱이 미리 막아도 서버가 다시 센다</b> — 권한(내 근무 종류, 그 종류의 시간대), 날 수 상한, 같은 날 같은 시간대.
 *
 * <ul>
 *   <li>종류·시간대·상한 가운데 하나라도 틀리면 아무것도 만들지 않는다
 *   <li><b>같은 날 같은 시간대</b>가 이미 있거나 요청 안에 두 번 오면 그것만 빼고 나머지를 만든다 — 뺀 것은 {@code skipped}
 *       ({@link SkippedShift#ALREADY_EXISTS})로 돌려준다(Q2 ①). 응답을 못 받고 다시 보내도 두 벌이 되지 않는다. 앱은 애초에 칠하지
 *       못하게 막고, 이 동작은 다른 기기와의 경합에 대비한 마지막 안전망이다
 *   <li>다른 시간대면 같은 날 여럿이어도 된다(화면 Q4). 시간이 겹치는 것은 막지 않는다
 * </ul>
 *
 * <p>확인은 트랜잭션 밖에서, 쓰기는 {@link SaveNewSchedules}의 한 트랜잭션에서 한다({@code CreateSchedules}와 같은 꼴). 저장소가 그 시간대를
 * 잠그고 다시 보며, 마지막 지킴은 DB의 제약 트리거다 — 그 사이 다른 기기가 같은 날을 넣어 저장이 거절되면 이미 있는 날을 다시 읽어 그날만 빼고
 * 한 번 더 넣는다.
 */
public class CreateShiftSchedules {

    private final ScheduleCategoryOwnership categories;
    private final ShiftTypes shiftTypes;
    private final ShiftDays shiftDays;
    private final SaveNewSchedules saveNew;
    private final ShiftBatchLimit limit;

    public CreateShiftSchedules(
            ScheduleCategoryOwnership categories,
            ShiftTypes shiftTypes,
            ShiftDays shiftDays,
            SaveNewSchedules saveNew,
            ShiftBatchLimit limit) {
        this.categories = categories;
        this.shiftTypes = shiftTypes;
        this.shiftDays = shiftDays;
        this.saveNew = saveNew;
        this.limit = limit;
    }

    /**
     * @throws ShiftBatchLimitExceededException 날이 상한보다 많다
     * @throws ShiftCategoryRequiredException 종류의 성격이 근무가 아니다
     * @throws ShiftTypeNotFoundException 어느 날의 시간대가 그 종류의 것이 아니다
     * @throws InvalidShiftTimeException 이날만 바꾼 시각의 시작과 끝이 같다
     */
    public ShiftBatchResult create(UUID userId, ShiftScheduleBatch batch) {
        if (batch.days().size() > limit.maxDaysPerBatch()) {
            throw new ShiftBatchLimitExceededException(limit.maxDaysPerBatch());
        }
        categories.requireOwned(userId, batch.categoryId());
        ShiftCategory category = shiftTypes
                .shiftCategory(userId, batch.categoryId())
                .orElseThrow(() -> new ShiftCategoryRequiredException(batch.categoryId()));
        List<LocalDate> unknown = batch.days().stream()
                .filter(day -> category.type(day.shiftTypeId()).isEmpty())
                .map(ShiftDay::date)
                .distinct()
                .toList();
        if (!unknown.isEmpty()) {
            throw new ShiftTypeNotFoundException(unknown);
        }
        ZoneId zone = zoneOf(batch.timezone());
        String title = batch.title() == null || batch.title().isBlank() ? category.name() : batch.title();

        Map<ShiftDayKey, Schedule> planned = new HashMap<>();
        List<ShiftDay> ordered = new ArrayList<>();
        Set<ShiftDayKey> seen = new HashSet<>();
        List<ShiftDay> repeated = new ArrayList<>();
        for (ShiftDay day : batch.days()) {
            if (!seen.add(day.key())) {
                repeated.add(day);
                continue;
            }
            planned.put(day.key(), scheduleFor(userId, batch, category, day, title, zone));
            ordered.add(day);
        }

        try {
            return save(category, ordered, planned, repeated, taken(ordered));
        } catch (ShiftAlreadyExistsException raced) {
            // 확인과 저장 사이에 다른 기기가 같은 날을 넣었다 — 묶음 전체가 되돌아갔다. 지금 있는 날을 다시 읽어 한 번 더.
            return save(category, ordered, planned, repeated, taken(ordered));
        }
    }

    private ShiftBatchResult save(
            ShiftCategory category,
            List<ShiftDay> ordered,
            Map<ShiftDayKey, Schedule> planned,
            List<ShiftDay> repeated,
            Set<ShiftDayKey> taken) {
        List<Schedule> fresh = new ArrayList<>();
        Set<ShiftDayKey> skippedKeys = new LinkedHashSet<>();
        for (ShiftDay day : ordered) {
            if (taken.contains(day.key())) {
                skippedKeys.add(day.key());
            } else {
                fresh.add(planned.get(day.key()));
            }
        }
        List<Schedule> saved = fresh.isEmpty() ? List.of() : saveNew.save(fresh);
        List<SkippedShift> skipped = new ArrayList<>();
        for (ShiftDay day : ordered) {
            if (skippedKeys.contains(day.key())) {
                skipped.add(skippedOf(category, day));
            }
        }
        repeated.forEach(day -> skipped.add(skippedOf(category, day)));
        List<Schedule> created = saved.stream()
                .sorted(Comparator.comparing(
                                (Schedule schedule) -> schedule.startAt().toInstant())
                        .thenComparing(schedule -> schedule.personalShift().code()))
                .toList();
        return new ShiftBatchResult(created, skipped);
    }

    private Set<ShiftDayKey> taken(List<ShiftDay> days) {
        if (days.isEmpty()) {
            return Set.of();
        }
        Set<UUID> typeIds = new LinkedHashSet<>();
        LocalDate from = days.get(0).date();
        LocalDate to = from;
        for (ShiftDay day : days) {
            typeIds.add(day.shiftTypeId());
            from = day.date().isBefore(from) ? day.date() : from;
            to = day.date().isAfter(to) ? day.date() : to;
        }
        return shiftDays.taken(typeIds, from, to);
    }

    private static Schedule scheduleFor(
            UUID userId, ShiftScheduleBatch batch, ShiftCategory category, ShiftDay day, String title, ZoneId zone) {
        ShiftTypeRef type = category.type(day.shiftTypeId()).orElseThrow();
        LocalTime start = day.start() != null ? day.start() : type.start();
        LocalTime end = day.end() != null ? day.end() : type.end();
        if (start.withSecond(0).withNano(0).equals(end.withSecond(0).withNano(0))) {
            throw new InvalidShiftTimeException(day.date());
        }
        ShiftSpan span = ShiftSpan.of(
                day.date(), start.withSecond(0).withNano(0), end.withSecond(0).withNano(0), zone);
        NewSchedule input = new NewSchedule(
                title,
                batch.description(),
                span.start(),
                span.end(),
                false,
                zone.getId(),
                batch.location(),
                null,
                category.id(),
                batch.reminderMinutesBeforeList(),
                ScheduleRecurrence.NONE,
                null,
                ExternalCalendarLink.none(),
                List.of());
        Schedule plain = Schedule.create(userId, input);
        return plain.withPersonalShift(type.copy(), span.start(), span.end());
    }

    private static SkippedShift skippedOf(ShiftCategory category, ShiftDay day) {
        String code = category.type(day.shiftTypeId()).map(ShiftTypeRef::code).orElse(null);
        return new SkippedShift(day.date(), day.shiftTypeId(), code, SkippedShift.ALREADY_EXISTS);
    }

    private static ZoneId zoneOf(String timezone) {
        try {
            return ZoneId.of(timezone);
        } catch (DateTimeException | NullPointerException e) {
            throw new InvalidTimezoneException(timezone, e);
        }
    }
}
