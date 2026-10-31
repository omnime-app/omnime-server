package com.jaeychoi.omnime.domain.schedule.shift;

import java.time.LocalDate;
import java.util.UUID;

/**
 * 만들지 않고 뺀 날.
 *
 * @param reason {@code ALREADY_EXISTS} — 같은 날 같은 시간대가 이미 있거나 요청 안에 두 번 왔다
 */
public record SkippedShift(LocalDate date, UUID shiftTypeId, String code, String reason) {

    public static final String ALREADY_EXISTS = "ALREADY_EXISTS";
}
