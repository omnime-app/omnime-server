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
    MEETING("회의", "#6366F2", CategoryType.PLAIN),
    DEADLINE("마감", "#F2941A", CategoryType.TODO),
    TASK("할 일", "#21B273", CategoryType.TODO),
    PERSONAL("개인", "#637387", CategoryType.PLAIN);

    private final String defaultName;
    private final String defaultColor;
    private final CategoryType defaultType;

    public String defaultName() {
        return defaultName;
    }

    public String defaultColor() {
        return defaultColor;
    }

    /**
     * 새로 가입하는 사람이 처음부터 만나는 성격. 마감과 할 일을 기본으로 두면 성격이라는 것이 있는 줄도
     * 모르고 지나간다.
     *
     * <p><b>이미 가입한 사람의 카테고리는 마이그레이션이 건드리지 않는다.</b> 쓰고 있던 것의 동작을 배포
     * 한 번으로 바꾸면 어제까지 없던 체크칸이 오늘 일정 다섯 건에 생긴다. 바꾸는 것은 사용자가 고르는 일이다.
     */
    public CategoryType defaultType() {
        return defaultType;
    }
}
