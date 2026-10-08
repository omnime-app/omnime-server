package com.jaeychoi.omnime.domain.moderation.report;

import com.jaeychoi.omnime.support.common.DomainException;

/** 나 자신·내 모임·내가 만든 일정·조율은 신고할 수 없다. HTTP 400 {@code REPORT_TARGET_OWN}. */
public class OwnReportTargetException extends DomainException {

    public OwnReportTargetException(ReportTargetType type) {
        super("Cannot report your own " + type);
    }
}
