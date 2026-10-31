package com.jaeychoi.omnime.domain.schedule.shift;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;

/**
 * 근무 종류와 그 근무 시간대. {@code domain:schedule}은 종류의 성격을 알지 못하므로 포트로 둔다 — {@code ItineraryCategories}와 같은
 * 자리다(개인 근무 서버 설계 1절).
 */
public interface ShiftTypes {

    /** 근무 종류가 없는 사람. 이 포트를 모르는 조립(시험 등)이 쓴다. */
    ShiftTypes NONE = new ShiftTypes() {
        @Override
        public Set<UUID> shiftCategoryIds(UUID userId) {
            return Set.of();
        }

        @Override
        public Optional<ShiftCategory> shiftCategory(UUID userId, UUID categoryId) {
            return Optional.empty();
        }
    };

    /** 그 사람의 종류 가운데 성격이 지금 근무인 것. */
    Set<UUID> shiftCategoryIds(UUID userId);

    /** 그 사람의 근무 종류와 시간대. 남의 종류이거나 성격이 근무가 아니면 빈 값이다. */
    Optional<ShiftCategory> shiftCategory(UUID userId, UUID categoryId);

    /**
     * <b>근무 종류의 일정은 반복하지 않는다</b>(화면 Q5, 서버가 400 {@code SHIFT_NO_RECURRENCE}로 지킨다). 만들기·고치기·근무 종류로
     * 옮기기가 모두 이 자리를 지난다. 근무가 아닌 종류나 종류 없는 일정은 그대로 둔다.
     *
     * @throws ShiftRecurrenceNotAllowedException 근무 종류인데 반복이 있다
     */
    default Schedule requireNoRecurrence(UUID userId, Schedule schedule) {
        if (schedule.categoryId() != null
                && schedule.recurrence() != ScheduleRecurrence.NONE
                && shiftCategoryIds(userId).contains(schedule.categoryId())) {
            throw new ShiftRecurrenceNotAllowedException(schedule.categoryId());
        }
        return schedule;
    }

    /**
     * <b>근무 종류에 놓이는 일정에는 개인 근무 칸(시간대에서 복사한 값)이 있다.</b> 근무 시간대 없는 근무는 근무 시간 합계·근무 띠에서
     * 셀 수 없다. 만들기·고치기의 결과가 모두 이 자리를 지난다 — 일반 일정 만들기(앱·묶음·AI 제안 받아들이기)는 시간대를 싣지 못하므로
     * 근무 종류를 고르면 막히고(근무는 근무 넣기로 만든다), 고치기로 근무 종류에 넣으려면 {@code shiftTypeId}를 함께 보낸다. 시간대를
     * 나중에 지워 {@code typeId}만 빈 근무는 복사값이 남아 있어 근무로 본다.
     *
     * @throws ShiftTypeRequiredException 근무 종류인데 근무 시간대가 없다
     */
    default Schedule requireShiftType(UUID userId, Schedule schedule) {
        if (schedule.categoryId() != null
                && schedule.personalShift() == null
                && shiftCategoryIds(userId).contains(schedule.categoryId())) {
            throw new ShiftTypeRequiredException(schedule.categoryId());
        }
        return schedule;
    }
}
