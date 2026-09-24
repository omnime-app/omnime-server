package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.Locale;

/**
 * 이름·날짜 없이 "그거·방금 만든 일정"으로 가리킨 제안에서 <b>서버가 무엇을 보고 대상을 골랐는지</b>. 카드가
 * "방금 만든 일정" / "최근 일정"을 붙여 무엇을 짚었는지 보인다. 그 밖의 제안에는 없다.
 */
public enum TargetPickedBy {

    /** AI 제안으로 만들거나 바꾼 일정 중 가장 최근 것(30분 안, 메신저면 같은 방). */
    RECENT_AI,

    /** 그런 것이 없어, 만들거나 고친 일정 중 가장 최근 것(하루 안). */
    RECENT_EDIT;

    /** 저장된 값을 읽는다. 모르는 값은 없는 것으로 읽는다 — 낱말 하나로 목록 조회를 500으로 만들지 않는다. */
    public static TargetPickedBy of(String value) {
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
