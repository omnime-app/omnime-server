package com.jaeychoi.omnime.domain.schedule.usecase;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.PersonalShift;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftSpan;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftTypeNotFoundException;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftTypeRef;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftTypes;

public class UpdateSchedule {

    private final ScheduleRepository schedules;
    private final ScheduleCategoryOwnership categories;
    private final ItineraryCategories itineraries;
    /** 근무 종류의 반복 막기와 개인 근무의 시간대 바꾸기. */
    private final ShiftTypes shiftTypes;

    public UpdateSchedule(
            ScheduleRepository schedules,
            ScheduleCategoryOwnership categories,
            ItineraryCategories itineraries,
            ShiftTypes shiftTypes) {
        this.schedules = schedules;
        this.categories = categories;
        this.itineraries = itineraries;
        this.shiftTypes = shiftTypes;
    }

    /** 근무 종류를 모르는 조립. */
    public UpdateSchedule(
            ScheduleRepository schedules, ScheduleCategoryOwnership categories, ItineraryCategories itineraries) {
        this(schedules, categories, itineraries, ShiftTypes.NONE);
    }

    /** 여정 종류를 모르는 조립. */
    public UpdateSchedule(ScheduleRepository schedules, ScheduleCategoryOwnership categories) {
        this(schedules, categories, ItineraryCategories.NONE);
    }

    /**
     * 읽고 고쳐 저장하는 일을 {@link ScheduleRepository#update}에 통째로 맡긴다. 여기서 읽어서 여기서
     * 저장하면 두 요청이 서로의 수정을 덮어쓴다 — 이유는 그 포트에 적어 뒀다.
     *
     * <p>카테고리 소유 확인은 그보다 <b>먼저</b> 한다. 남의 카테고리를 붙이려는 요청이라면 일정에는
     * 아무 일도 일어나지 않아야 하고, 확인이 실패해도 되돌릴 것이 없어야 한다.
     *
     * <p>개인 근무: 시각만 바꾸면 시간대와 복사값은 그대로이고 근무 날만 새 시작으로 다시 센다("이날만 시각 바꾸기"). 그날 같은
     * 시간대가 이미 있으면 저장소가 409 {@code SHIFT_ALREADY_EXISTS}로 올린다. 시간대 바꾸기는 {@link #retyped}.
     */
    public Schedule update(UUID userId, UUID id, ScheduleUpdate update) {
        if (update.categoryId() != null && !update.clearCategory()) {
            categories.requireOwned(userId, update.categoryId());
        }
        return schedules
                // 여정 종류로 옮기거나 여정에 시각·반복을 붙이는 수정도 여정의 모양으로 접는다 — 저장된 값이
                // 언제나 여정 규칙을 지키게. 근무 종류로 옮기거나 근무에 반복을 붙이는 수정은 막는다. 고친 결과가
                // 근무 종류면 개인 근무 칸이 있어야 한다 — 근무 종류로 옮기려면 근무 시간대를 함께 보낸다.
                .update(
                        id,
                        userId,
                        current -> itineraries.shaped(
                                userId,
                                shiftTypes.requireShiftType(
                                        userId,
                                        shiftTypes.requireNoRecurrence(
                                                userId, retyped(userId, current, current.applying(update), update)))))
                .orElseThrow(() -> new ScheduleNotFoundException(id));
    }

    /**
     * 개인 근무의 시간대를 바꾼다(D → N, Q4 ①). 고친 뒤 종류의 시간대여야 하고(아니면 400 {@code SHIFT_TYPE_NOT_FOUND}), 약칭·이름·
     * 색을 새 시간대에서 다시 복사한다. 시각은 새 시간대로 그 근무 날에 다시 채운다 — <b>앱은 고치지 않은 칸도 다시 보내므로</b> 보낸
     * 시각이 지금과 같으면 고치지 않은 것으로 보고 새 시간대의 시각을 쓴다. 다른 시각을 함께 보냈으면 그 시각을 따른다. 지금과 같은
     * 시간대를 보내면 아무것도 다시 복사하지 않는다 — 그 사이 시간대 이름을 고쳤어도 지난 근무는 그대로다.
     */
    private Schedule retyped(UUID userId, Schedule current, Schedule after, ScheduleUpdate update) {
        UUID typeId = update.shiftTypeId();
        if (typeId == null) {
            return after;
        }
        LocalDate day = current.personalShift() != null
                        && current.personalShift().date() != null
                ? current.personalShift().date()
                : current.startAt().atZoneSameInstant(current.timezone()).toLocalDate();
        ShiftTypeRef type = after.categoryId() == null
                ? null
                : shiftTypes
                        .shiftCategory(userId, after.categoryId())
                        .flatMap(category -> category.type(typeId))
                        .orElse(null);
        if (type == null) {
            throw new ShiftTypeNotFoundException(List.of(day));
        }
        if (after.personalShift() != null && typeId.equals(after.personalShift().typeId())) {
            return after;
        }
        // 연장은 따로 된 표(근무 일정 + 사람)라 시간대를 바꿔도 그대로 남는다.
        PersonalShift copied = type.copy();
        boolean timesUntouched =
                sameInstant(update.startAt(), current.startAt()) && sameInstant(update.endAt(), current.endAt());
        if (!timesUntouched) {
            return after.withPersonalShift(copied, after.startAt(), after.endAt());
        }
        ShiftSpan span = ShiftSpan.of(day, type.start(), type.end(), after.timezone());
        return after.withPersonalShift(copied, span.start(), span.end());
    }

    private static boolean sameInstant(OffsetDateTime sent, OffsetDateTime current) {
        return sent == null || (current != null && sent.toInstant().equals(current.toInstant()));
    }
}
