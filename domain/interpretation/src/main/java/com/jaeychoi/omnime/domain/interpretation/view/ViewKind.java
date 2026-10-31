package com.jaeychoi.omnime.domain.interpretation.view;

import java.util.Locale;
import java.util.Optional;

/**
 * 달력 보기가 거르는 <b>성격</b>. 확정 쪽의 {@code CategoryType}과 값이 같지만 별도 타입이다 — {@code domain:interpretation}은
 * {@code domain:category}를 알지 못하고, 둘 사이의 변환은 {@code app:api}가 한다. 제안의 {@code DraftCategoryKind}와 같은 선인데,
 * 그쪽은 여정·근무를 담지 않아 넷이고 보기는 있는 일정을 그대로 보여 주므로 확정 쪽과 같은 여섯이다.
 *
 * <p>성격은 일정이 아니라 <b>보는 사람이 보는 종류</b>에서 온다 — 내 일정은 내 종류, 함께하는 일정은 소유자 종류의 성격이다.
 */
public enum ViewKind {
    PLAIN,
    TODO,
    CHALLENGE,
    ANNIVERSARY,
    ITINERARY,
    /**
     * 근무. 보기는 있는 일정을 그대로 보여 주므로 확정 쪽 성격이 생기면 여기도 함께 생긴다 — 빠지면 근무 종류를 가진 사람(지금
     * 회원 모두)의 달력 보기가 성격을 옮기다 멈춘다.
     */
    SHIFT;

    /**
     * 체크가 붙는 성격인가 — 할 일과 챌린지. "남은 할 일"·"끝낸 거"처럼 해냈는지로 거르는 말은 이 성격에서만 뜻이 있다.
     */
    public boolean checkable() {
        return this == TODO || this == CHALLENGE;
    }

    /** 모델이 적은 이름. 모르는 이름은 빈 값이다 — 거르지 않는 편이 엉뚱한 성격으로 거르는 것보다 낫다. */
    public static Optional<ViewKind> of(String value) {
        if (value == null) {
            return Optional.empty();
        }
        String normalized = value.strip().toUpperCase(Locale.ROOT);
        for (ViewKind candidate : values()) {
            if (candidate.name().equals(normalized)) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }
}
