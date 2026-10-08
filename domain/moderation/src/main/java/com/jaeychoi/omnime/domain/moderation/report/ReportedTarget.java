package com.jaeychoi.omnime.domain.moderation.report;

import java.util.UUID;

/**
 * 신고한 사람이 볼 수 있는 대상의 모습.
 *
 * @param subjectUserId 대상에 책임이 있는 사람(정지할 사람)
 * @param teamId 대상이 속한 모임(숨길 모임). 없으면 비어 있다
 * @param ownedByReporter 신고한 사람의 것이다 — 나 자신·내 모임·내가 만든 일정·조율은 신고할 수 없다
 */
public record ReportedTarget(UUID subjectUserId, UUID teamId, boolean ownedByReporter) {}
