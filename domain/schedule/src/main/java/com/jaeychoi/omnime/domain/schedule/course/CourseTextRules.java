package com.jaeychoi.omnime.domain.schedule.course;

/**
 * 사용자가 적을 수 있는 글 길이. <b>늘어날 때만</b> 본다 — 한도가 내려가 이미 더 긴 글을 가진 줄도 다른 칸은 고칠 수 있어야 한다.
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
        int length = value == null ? 0 : value.strip().length();
        int allowed = Math.max(max, previous == null ? 0 : previous.length());
        if (length > allowed) {
            throw new InvalidCourseStopException(field + " must be at most " + max + " characters");
        }
    }
}
