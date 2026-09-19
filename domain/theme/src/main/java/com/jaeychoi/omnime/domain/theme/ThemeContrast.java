package com.jaeychoi.omnime.domain.theme;

import java.util.ArrayList;
import java.util.List;

/**
 * 테마의 글자가 바탕 위에서 읽히는지(WCAG 대비 비율). 앱의 {@code ThemeContrastTests}와 같은 기준이다 —
 * 앱에 들어 있는 테마는 앱의 시험이, 서버에서 내려 주는 테마는 이것이 지킨다.
 *
 * <ul>
 *   <li>본문 글자: 바탕·카드 위 4.5:1
 *   <li>보조 글자: 바탕·카드 위 3:1
 *   <li>강조색 위 글자 3:1, 강조색은 바탕 위 3:1
 *   <li>휴일·토요일 색: 바탕 위 3:1
 * </ul>
 */
public final class ThemeContrast {

    static final double BODY = 4.5;
    static final double LARGE = 3.0;

    /** 모자란 곳을 사람이 읽을 문장으로. 비어 있으면 통과. */
    public static List<String> problems(ThemeColors colors) {
        List<String> problems = new ArrayList<>();
        check(problems, "본문 글자 / 바탕", colors.textPrimary(), colors.background(), BODY);
        check(problems, "본문 글자 / 카드", colors.textPrimary(), colors.surface(), BODY);
        check(problems, "보조 글자 / 바탕", colors.textSecondary(), colors.background(), LARGE);
        check(problems, "보조 글자 / 카드", colors.textSecondary(), colors.surface(), LARGE);
        check(problems, "강조색 위 글자", colors.onAccent(), colors.accent(), LARGE);
        check(problems, "강조색 / 바탕", colors.accent(), colors.background(), LARGE);
        check(problems, "휴일 / 바탕", colors.holiday(), colors.background(), LARGE);
        check(problems, "토요일 / 바탕", colors.saturday(), colors.background(), LARGE);
        return problems;
    }

    static double ratio(String first, String second) {
        double a = luminance(first);
        double b = luminance(second);
        return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
    }

    private static void check(List<String> problems, String label, String fore, String back, double minimum) {
        double ratio = ratio(fore, back);
        if (ratio < minimum) {
            problems.add("%s 대비 %.2f:1 (최소 %.1f:1)".formatted(label, ratio, minimum));
        }
    }

    private static double luminance(String hex) {
        int value = Integer.parseInt(hex.substring(1), 16);
        return 0.2126 * linear((value >> 16) & 0xFF)
                + 0.7152 * linear((value >> 8) & 0xFF)
                + 0.0722 * linear(value & 0xFF);
    }

    private static double linear(int channel) {
        double c = channel / 255.0;
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    private ThemeContrast() {}
}
