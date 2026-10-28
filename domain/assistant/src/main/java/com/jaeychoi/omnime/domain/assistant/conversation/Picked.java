package com.jaeychoi.omnime.domain.assistant.conversation;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.ref.EntityKind;

/**
 * 사람이 앱에서 직접 고른 것(@모임, #일정) — 말의 어느 자리인지와 함께. 턴이 시작될 때 보이는 것만 참조로 바꿔 그 자리 뒤에 붙인다
 * ("@러닝크루[t1] 토요일 러닝"). 보이지 않으면 아무것도 붙이지 않는다 — 있는지조차 모델이 모른다.
 *
 * @param start 턴 글에서 고른 글자의 시작
 * @param length 고른 글자의 길이
 * @param note 참조 옆에 붙일 짧은 말(반복 일정의 회차 날짜 등). id는 넣지 않는다
 */
public record Picked(EntityKind kind, UUID id, int start, int length, Optional<String> note) {
    public Picked {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(id, "id");
        note = note == null ? Optional.empty() : note;
        if (start < 0 || length <= 0) {
            throw new IllegalArgumentException("a pick must cover part of the text");
        }
    }
}
