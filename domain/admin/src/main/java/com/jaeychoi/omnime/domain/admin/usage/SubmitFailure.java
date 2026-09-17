package com.jaeychoi.omnime.domain.admin.usage;

/** 앱이 제출하지 못한 한 갈래. 값이 없는 속성은 {@code (unknown)}이다. */
public record SubmitFailure(String source, String reason, long users, long events) {}
