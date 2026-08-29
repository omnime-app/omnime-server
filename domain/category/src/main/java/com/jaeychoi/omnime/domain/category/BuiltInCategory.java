package com.jaeychoi.omnime.domain.category;

import lombok.RequiredArgsConstructor;

/** 가입 직후 코드로 만들어지는 기본 카테고리 4개. 순서가 {@link ScheduleCategory#sortOrder()}의 초기값이 된다. */
@RequiredArgsConstructor
public enum BuiltInCategory {
    MEETING("회의", CategoryColor.INDIGO),
    DEADLINE("마감", CategoryColor.ORANGE),
    TASK("할 일", CategoryColor.GREEN),
    PERSONAL("개인", CategoryColor.SLATE);

    private final String defaultName;
    private final CategoryColor defaultColor;

    public String defaultName() {
        return defaultName;
    }

    public CategoryColor defaultColor() {
        return defaultColor;
    }
}
