package com.jaeychoi.omnime.domain.interpretation.view;

import java.util.Locale;
import java.util.Optional;

/**
 * 해냈는지로 거르는 말. "남은 할 일"·"안 한 거"는 {@link #OPEN}, "끝낸 거"·"한 거"는 {@link #DONE}이다.
 *
 * <p>체크가 붙는 성격({@link ViewKind#checkable})에만 뜻이 있다. 이 값이 있으면 체크가 없는 일정(약속·기념일·여정, 종류 없는
 * 일정)은 결과에서 빠진다 — "남은 할 일"에 회의가 섞이면 안 된다.
 */
public enum ViewStatus {
    OPEN,
    DONE;

    /** 모델이 적은 이름. 모르는 이름은 빈 값이다. */
    public static Optional<ViewStatus> of(String value) {
        if (value == null) {
            return Optional.empty();
        }
        String normalized = value.strip().toUpperCase(Locale.ROOT);
        for (ViewStatus candidate : values()) {
            if (candidate.name().equals(normalized)) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }
}
