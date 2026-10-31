package com.jaeychoi.omnime.domain.schedule.shift;

import java.time.LocalTime;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.PersonalShift;

/**
 * 근무 종류의 근무 시간대 하나를 일정 쪽에서 본 모양. 시간대는 {@code domain:category}의 것이라 {@link ShiftTypes}가 옮겨 준다.
 *
 * @param code 약칭("N")
 * @param breakMinutes 휴게(분). 넣을 때 일정에 복사한다 — 근무 시간 합계가 지난 근무에서 바뀌지 않게
 */
public record ShiftTypeRef(
        UUID id, String name, String code, LocalTime start, LocalTime end, int breakMinutes, String color) {

    /** 지금 값을 복사한 개인 근무. 날짜는 일정이 시작 시각으로 채운다. */
    public PersonalShift copy() {
        return PersonalShift.copyOf(id, code, name, color, breakMinutes);
    }
}
