package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.Locale;

/**
 * 반복 일정을 가리킨 변경·취소가 <b>그 회차 하나</b>를 말하는지, <b>계열 전부</b>를 말하는지.
 *
 * <p>모델이 말하지 않았으면 비어 있고, 반복 계열을 가리킨 제안에서는 {@link #THIS}로 읽는다(2026-09-24 결정 Q6) —
 * "이번 주 회의 취소"는 대개 한 번이고, 전부 지우는 쪽이 되돌리기 더 어렵다.
 *
 * <p><b>반영은 수락하는 앱이 정한다.</b> 새 앱(1.8.0~)은 카드에서 고른 값을 수락 본문의 {@code occurrenceScope}로 보내고,
 * {@link #THIS}면 찾을 때 고정한 회차 하나에만 반영한다(회차 예외). 옛 앱은 그 칸을 보내지 않아 계열 전체에 반영된다 — 그
 * 카드가 "모든 회차가 함께 바뀌어요"를 보여 주기 때문이다. 자동 반영에는 고를 앱이 없어, 반복 대상은 언제나 확인을 받는다.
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
