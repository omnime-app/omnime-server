package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.Locale;

/**
 * AI가 읽어낸 반복 주기. 확정 일정의 {@code ScheduleRecurrence}와 값이 같지만 별도 타입이다 —
 * {@code domain:interpretation}은 {@code domain:schedule}을 알지 못하고, 둘 사이의 변환은
 * {@code app:api}가 한다. 출처 키({@code InterpretationSource} / {@code InputSourceKey})와 같은 선이다.
 */
public enum DraftRecurrence {
    NONE,
    DAILY,
    WEEKLY,
    MONTHLY,
    YEARLY;

    /**
     * 모델이 돌려준 문자열을 주기로 읽는다. 모르는 값은 예외가 아니라 {@link #NONE}이다.
     *
     * <p>확정 일정의 {@code recurrence_rule}은 RRULE 문자열이 아니라 이 다섯 값의 열거형이다. 모델이
     * {@code "FREQ=WEEKLY;BYDAY=TU"}처럼 그럴듯한 다른 표기를 돌려주는 것을 막을 방법은 없으므로,
     * 여기서 걸러 내지 않으면 그 값이 그대로 저장되어 일정 목록 조회가 통째로 500이 된다. 반복 여부
     * 하나 때문에 해석 전체를 실패시키지도 않는다 — 반복하지 않는 일정으로 남기는 편이 낫다.
     */
    public static DraftRecurrence of(String value) {
        if (value == null) {
            return NONE;
        }
        String normalized = value.strip().toUpperCase(Locale.ROOT);
        for (DraftRecurrence candidate : values()) {
            if (candidate.name().equals(normalized)) {
                return candidate;
            }
        }
        return NONE;
    }
}
