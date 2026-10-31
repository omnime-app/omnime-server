package com.jaeychoi.omnime.domain.schedule.shift;

/**
 * 근무 여러 날 만들기 한 번에 담는 날 수({@code plans.shift.max-days-per-batch}, 기본 62 — 두 달). 요금제마다 다르지 않아 한 벌이다.
 * 앱은 {@code GET /v1/me/plan}의 {@code limits.maxShiftDaysPerBatch}로 읽어 미리 막는다.
 */
public record ShiftBatchLimit(int maxDaysPerBatch) {

    public ShiftBatchLimit {
        if (maxDaysPerBatch < 1) {
            throw new IllegalArgumentException("maxDaysPerBatch must be positive");
        }
    }
}
