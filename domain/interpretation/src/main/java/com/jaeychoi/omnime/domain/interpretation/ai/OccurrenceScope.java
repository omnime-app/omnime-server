package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.Locale;

/**
 * 반복 일정을 가리킨 변경·취소가 <b>그 회차 하나</b>를 말하는지, <b>계열 전부</b>를 말하는지.
 *
 * <p>모델이 말하지 않았으면 비어 있고, 반복 계열을 가리킨 제안에서는 {@link #THIS}로 읽는다(2026-09-24 결정 Q6) —
 * "이번 주 회의 취소"는 대개 한 번이고, 전부 지우는 쪽이 되돌리기 더 어렵다.
 *
 * <p><b>지금은 칸만 있다.</b> 회차 하나만 바꾸거나 지우는 길(회차 예외)이 아직 없어, 반영하면 여전히 계열 전체가
 * 바뀐다. 그래서 이 칸이 선 제안은 언제나 확인을 받는다. {@link #THIS}를 실제로 따르는 일은 3-7의 둘째 단계다.
 */
public enum OccurrenceScope {

    /** 가리킨 회차 하나. */
    THIS,

    /** 계열 전부 — "매주 회의 전부", "앞으로 계속". */
    ALL;

    /** 모델이 준 값을 읽는다. 모르는 값은 말하지 않은 것으로 본다 — 칸 하나로 해석 전체를 버리지 않는다. */
    public static OccurrenceScope of(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return valueOf(value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }
}
