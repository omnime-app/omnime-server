package com.jaeychoi.omnime.domain.category;

import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 일정 카테고리. {@code builtInKey}가 있으면 가입 시드가 만든 항목이지만, 그 뒤로는 사용자가 직접 만든
 * 카테고리와 완전히 같다 — 이름·색을 바꿀 수 있고 지울 수도 있다.
 *
 * <p>색은 고정 팔레트가 아니라 {@code #RRGGBB} 헥스 문자열이고, 저장 전에 대문자로 정규화한다. 같은
 * 색이 {@code #6366f2}와 {@code #6366F2} 두 형태로 남으면 클라이언트가 색을 비교할 수 없다.
 */
public record ScheduleCategory(
        UUID id, UUID userId, String name, String color, CategoryType type, BuiltInCategory builtInKey, int sortOrder) {

    public ScheduleCategory {
        // 성격은 나중에 생긴 칸이다. 비어 있으면 기본으로 읽는다 — 성격이 없었던 것의 이름이 기본이다.
        type = type == null ? CategoryType.PLAIN : type;
    }

    private static final Pattern HEX_COLOR = Pattern.compile("#[0-9A-Fa-f]{6}");

    public static ScheduleCategory createUserCategory(
            UUID userId, String name, String color, CategoryType type, int sortOrder) {
        return new ScheduleCategory(UUID.randomUUID(), userId, name, normalizedColor(color), type, null, sortOrder);
    }

    public static ScheduleCategory createBuiltIn(UUID userId, BuiltInCategory builtInKey, int sortOrder) {
        return new ScheduleCategory(
                UUID.randomUUID(),
                userId,
                builtInKey.defaultName(),
                normalizedColor(builtInKey.defaultColor()),
                builtInKey.defaultType(),
                builtInKey,
                sortOrder);
    }

    public boolean isBuiltIn() {
        return builtInKey != null;
    }

    /** 준 필드만 바꾼 새 카테고리를 만든다. 성격·{@code builtInKey}·{@code sortOrder}는 이 수정 범위 밖이라 바뀌지 않는다. */
    public ScheduleCategory applying(CategoryUpdate update) {
        String newName = update.name() != null ? update.name() : name;
        String newColor = update.color() != null ? normalizedColor(update.color()) : color;
        return new ScheduleCategory(id, userId, newName, newColor, type, builtInKey, sortOrder);
    }

    /** 성격만 바꾼 새 카테고리. {@link ChangeCategoryType}만 부른다 — 일정 정리 없이 성격이 바뀌지 않게. */
    ScheduleCategory withType(CategoryType newType) {
        return new ScheduleCategory(id, userId, name, color, newType, builtInKey, sortOrder);
    }

    /** {@code #RGB} 축약, 색 이름, 알파 채널은 모두 거부한다. 저장 형태는 하나뿐이어야 한다. */
    static String normalizedColor(String color) {
        if (color == null || !HEX_COLOR.matcher(color).matches()) {
            throw new InvalidCategoryColorException(color);
        }
        return color.toUpperCase(Locale.ROOT);
    }
}
