package com.jaeychoi.omnime.domain.theme;

import java.util.ArrayList;
import java.util.List;

/**
 * 테마의 글자가 바탕 위에서 읽히는지(WCAG 대비 비율). 앱의 {@code ThemeContrastTests}와 같은 기준이다 —
 * 앱에 들어 있는 테마는 앱의 시험이, 서버에서 내려 주는 테마는 이것이 지킨다.
 *
 * <p>모두 본문과 같은 4.5:1이다. 보조 글자는 캡션·작은 본문이고, 강조색은 버튼 글자 바탕이자 글자색이며,
 * 휴일·토요일은 13pt 날짜 숫자라 큰 글자 기준(3:1)을 쓸 자리가 없다. 3:1만 보던 때 밝은 테마 여럿이 4.0 안팎으로
 * 통과했다(2026-10-31 UI 점검).
 */
public final class ThemeContrast {

    static final double BODY = 4.5;

    /** 모자란 곳을 사람이 읽을 문장으로. 비어 있으면 통과. */
    public static List<String> problems(ThemeColors colors) {
        List<String> problems = new ArrayList<>();
        check(problems, "본문 글자 / 바탕", colors.textPrimary(), colors.background(), BODY);
        check(problems, "본문 글자 / 카드", colors.textPrimary(), colors.surface(), BODY);
        check(problems, "보조 글자 / 바탕", colors.textSecondary(), colors.background(), BODY);
        check(problems, "보조 글자 / 카드", colors.textSecondary(), colors.surface(), BODY);
        check(problems, "강조색 위 글자", colors.onAccent(), colors.accent(), BODY);
        check(problems, "강조색 / 바탕", colors.accent(), colors.background(), BODY);
        check(problems, "휴일 / 바탕", colors.holiday(), colors.background(), BODY);
        check(problems, "토요일 / 바탕", colors.saturday(), colors.background(), BODY);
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
