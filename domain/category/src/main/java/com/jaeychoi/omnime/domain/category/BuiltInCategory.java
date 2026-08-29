package com.jaeychoi.omnime.domain.category;

import lombok.RequiredArgsConstructor;

/**
 * 가입 직후 코드로 만들어지는 기본 카테고리 4개. 순서가 {@link ScheduleCategory#sortOrder()}의 초기값이 된다.
 *
 * <p>여기서 만들어진 카테고리는 사용자 소유의 평범한 카테고리다 — 이름·색을 바꿀 수 있고 지울 수도
 * 있다. {@code builtInKey}는 가입 시드가 같은 항목을 두 번 만들지 않게 하는 식별자로만 남는다.
 */
@RequiredArgsConstructor
public enum BuiltInCategory {
    MEETING("회의", "#6366F2"),
    DEADLINE("마감", "#F2941A"),
    TASK("할 일", "#21B273"),
    PERSONAL("개인", "#637387");

    private final String defaultName;
    private final String defaultColor;

    public String defaultName() {
        return defaultName;
    }

    public String defaultColor() {
        return defaultColor;
    }
}
