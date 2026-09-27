package com.jaeychoi.omnime.domain.schedule.course;

/**
 * 사용자가 적을 수 있는 글 길이. <b>늘어날 때만</b> 본다 — 한도가 내려가 이미 더 긴 글을 가진 줄도 다른 칸은 고칠 수 있어야 한다.
 *
 * <p>글자는 <b>유니코드 코드 포인트</b>로 센다. {@code String.length()}(UTF-16 단위)로 세면 이모지 하나가 둘로 세어져, 앱 입력 칸이
 * 받아 준 40자를 서버가 거절한다(경계값 시험, 2026-09-27). 앱도 같은 단위(유니코드 스칼라 수)로 멈춘다.
 */
final class CourseTextRules {

    private CourseTextRules() {}

    static void check(CourseStopLimits limits, CourseStopDraft draft, CourseStop previous) {
        checkLength("title", draft.title(), previous == null ? null : previous.title(), limits.maxTitleLength());
        checkLength(
                "location",
                draft.location(),
                previous == null ? null : previous.location(),
                limits.maxLocationLength());
        checkLength("memo", draft.memo(), previous == null ? null : previous.memo(), limits.maxMemoLength());
    }

    private static void checkLength(String field, String value, String previous, int max) {
        int length = lengthOf(value == null ? null : value.strip());
        int allowed = Math.max(max, lengthOf(previous));
        if (length > allowed) {
            throw new InvalidCourseStopException(field + " must be at most " + max + " characters");
        }
    }

    private static int lengthOf(String value) {
        return value == null ? 0 : value.codePointCount(0, value.length());
    }
}
