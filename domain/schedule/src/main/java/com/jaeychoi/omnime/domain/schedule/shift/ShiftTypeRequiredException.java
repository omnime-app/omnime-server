package com.jaeychoi.omnime.domain.schedule.shift;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 만들기·고치기의 결과로 근무 종류에 놓이는 일정에 개인 근무 칸이 없다 — 400 {@code SHIFT_TYPE_REQUIRED}. 근무 종류의 새 일정은 근무
 * 넣기({@code POST /v1/categories/{id}/shift-schedules})로만 생기고, 다른 종류의 일정을 근무 종류로 옮길 때는 시간대를 함께 고른다.
 */
public class ShiftTypeRequiredException extends DomainException {

    public ShiftTypeRequiredException(UUID categoryId) {
        super("Shift category schedules need a shift type: " + categoryId);
    }
}
