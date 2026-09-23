package com.jaeychoi.omnime.domain.schedule.model;

import java.util.regex.Pattern;

import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleColorException;

/**
 * 일정 하나에 따로 붙이는 색. 비어 있는 것이 기본이다 — 앱은 종류(카테고리)의 색을 쓰고 이 칸을 비워 보낸다.
 *
 * <p>받는 모양은 {@code #RRGGBB} 하나다. 형식을 보지 않던 때는 "rainbow"가 그대로 저장됐다(2026-09-23 경계값
 * 시험). 저장된 값을 그리는 쪽은 그것을 풀 수 없다.
 */
final class ScheduleColor {

    private static final Pattern HEX = Pattern.compile("#[0-9A-Fa-f]{6}");

    private ScheduleColor() {}

    /** 빈 값은 "색 없음"이다. 그 밖에는 {@code #RRGGBB}만 받는다. */
    static String validated(String color) {
        if (color == null || color.isBlank()) {
            return null;
        }
        String trimmed = color.strip();
        if (!HEX.matcher(trimmed).matches()) {
            throw new InvalidScheduleColorException(color);
        }
        return trimmed;
    }
}
