package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.time.LocalDate;
import java.util.UUID;

/**
 * 찾을 때와 지금 시각이 다른 대상 하나. 앱은 "{이전} → {지금}으로 바뀌었어요"를 그린다.
 *
 * <p>"이번 회차만" 수락이면 회차 단위다 — {@code occurrenceDate}가 그 회차의 원래 날짜이고, 그 회차가 그사이 지워졌으면
 * {@code now}가 비고 {@code occurrenceCancelled}가 선다.
 */
public record TargetChange(
        UUID scheduleId,
        TargetSnapshot before,
        TargetSnapshot now,
        LocalDate occurrenceDate,
        boolean occurrenceCancelled) {

    /** 계열 단위의 바뀜. */
    public TargetChange(UUID scheduleId, TargetSnapshot before, TargetSnapshot now) {
        this(scheduleId, before, now, null, false);
    }
}
