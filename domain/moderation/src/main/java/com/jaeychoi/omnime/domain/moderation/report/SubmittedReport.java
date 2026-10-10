package com.jaeychoi.omnime.domain.moderation.report;

/** @param merged 24시간 안에 같은 대상을 이미 신고해 새 줄을 만들지 않았다 — {@code report}는 처음 줄이다 */
public record SubmittedReport(Report report, boolean merged) {}
