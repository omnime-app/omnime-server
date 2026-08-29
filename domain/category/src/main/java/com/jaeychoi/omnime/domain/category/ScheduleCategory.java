package com.jaeychoi.omnime.domain.category;

import java.util.UUID;

/**
 * 일정 카테고리. {@code builtInKey}가 있으면 가입 시 자동으로 만들어진 기본 카테고리이고, 이름·색은
 * 바꿀 수 있어도 지울 수는 없다({@link #isBuiltIn()}).
 */
public record ScheduleCategory(
        UUID id, UUID userId, String name, CategoryColor color, BuiltInCategory builtInKey, int sortOrder) {

    public static ScheduleCategory createUserCategory(UUID userId, String name, String color, int sortOrder) {
        return new ScheduleCategory(UUID.randomUUID(), userId, name, CategoryColor.fromValue(color), null, sortOrder);
    }

    public static ScheduleCategory createBuiltIn(UUID userId, BuiltInCategory builtInKey, int sortOrder) {
        return new ScheduleCategory(
                UUID.randomUUID(), userId, builtInKey.defaultName(), builtInKey.defaultColor(), builtInKey, sortOrder);
    }

    public boolean isBuiltIn() {
        return builtInKey != null;
    }

    /** 준 필드만 바꾼 새 카테고리를 만든다. {@code builtInKey}/{@code sortOrder}는 이 수정 범위 밖이라 바뀌지 않는다. */
    public ScheduleCategory applying(CategoryUpdate update) {
        String newName = update.name() != null ? update.name() : name;
        CategoryColor newColor = update.color() != null ? CategoryColor.fromValue(update.color()) : color;
        return new ScheduleCategory(id, userId, newName, newColor, builtInKey, sortOrder);
    }
}
