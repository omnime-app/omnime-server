package com.jaeychoi.omnime.domain.category;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * "공유" 종류 — 공유받은 일정이 달력에 보이는 색. 받은 일정의 종류는 소유자만 정하므로 받은 사람에게는 이 색 하나로 보인다
 * (2026-09-26 결정). 이름("공유")·성격은 고정이고 색만 바꾼다. 일정에 고를 수 있는 종류가 아니라서 종류 목록·종류 한도와
 * 따로 둔다 — 목록에 섞으면 옛 앱이 모르는 종류를 보통 종류로 읽어 일정에 붙일 수 있게 된다.
 */
@RequiredArgsConstructor
public class SharedCategoryColor {

    /** 한 번도 바꾸지 않은 사람의 색. 앱의 처음 값(#FFB937)과 같다. */
    public static final String DEFAULT_COLOR = "#FFB937";

    private final SharedCategoryColors colors;

    public String colorOf(UUID userId) {
        return colors.colorOf(userId).orElse(DEFAULT_COLOR);
    }

    /** @throws InvalidCategoryColorException {@code #RRGGBB}가 아니다 */
    public String change(UUID userId, String color) {
        String normalized = ScheduleCategory.normalizedColor(color);
        colors.save(userId, normalized);
        return normalized;
    }
}
