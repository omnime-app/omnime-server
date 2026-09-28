package com.jaeychoi.omnime.domain.interpretation.job;

import java.util.Locale;

/**
 * 이 잡이 <b>무엇을 하는 잡인지</b>. 지금까지 잡은 전부 "해석해서 제안을 만든다" 하나였다.
 *
 * <p><b>처리하는 길은 가르지 않는다.</b> 워커가 꺼내고, AI를 부르고, 제안을 남기고, 끝났다고 알리는
 * 길은 둘 다 같다 — 다른 것은 <b>어떤 지시문으로 부르느냐</b>와 <b>수락할 때 무엇을 하느냐</b>뿐이고,
 * 그 둘은 이미 조치({@code ProposalType})마다 갈려 있다.
 *
 * <p>이 값이 따로 필요한 이유는 <b>지시문을 고르는 자리</b>가 조치보다 앞서기 때문이다. 조치는 모델이
 * 답한 뒤에 정해지는데, 무엇을 물을지는 그 전에 정해야 한다.
 *
 * <p>모르는 값은 {@link #INTERPRET}이다. 지금까지 쌓인 행에는 이 칸이 비어 있고, 그것들은 전부 해석이다.
 */
public enum InterpretationPurpose {
    /** 보낸 글·사진에서 일정을 읽는다. 지금까지의 모든 잡이 이것이다. */
    INTERPRET,
    /** 이미 있는 일정의 메모를 하위 작업으로 나눈다. 대상 일정이 함께 온다. */
    SPLIT_STEPS,
    /**
     * 이미 있는 일정 하나를 읽어 쓸 만한 것을 모두 제안한다 — 메모 속 하위 작업, 메모가 말하는 다른 일정, 메모와 어긋나는
     * 제목·시각·장소·종류 고치기. 대상 일정이 함께 오고, 잡의 글은 요청할 때 읽은 메모다.
     */
    ANALYZE;

    public static InterpretationPurpose of(String value) {
        if (value == null) {
            return INTERPRET;
        }
        String normalized = value.strip().toUpperCase(Locale.ROOT);
        for (InterpretationPurpose candidate : values()) {
            if (candidate.name().equals(normalized)) {
                return candidate;
            }
        }
        return INTERPRET;
    }
}
