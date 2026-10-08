package com.jaeychoi.omnime.domain.moderation.report;

import com.jaeychoi.omnime.support.common.DomainException;

/** 신고할 대상이 없거나 신고한 사람에게 보이지 않는다. HTTP 404 {@code REPORT_TARGET_NOT_FOUND}. */
public class ReportTargetNotFoundException extends DomainException {

    public ReportTargetNotFoundException(ReportTargetType type) {
        super("Report target not found or not visible: " + type);
    }
}
