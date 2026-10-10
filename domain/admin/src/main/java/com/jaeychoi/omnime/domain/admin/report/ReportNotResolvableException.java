package com.jaeychoi.omnime.domain.admin.report;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 이 신고는 그 조치로 처리할 수 없다 — 이미 처리했거나({@code REPORT_ALREADY_RESOLVED}, 409), 모임에 속하지 않은 대상에 모임 숨김을
 * 골랐다({@code REPORT_NO_TEAM}, 400).
 */
public class ReportNotResolvableException extends DomainException {

    public enum Reason {
        ALREADY_RESOLVED,
        NO_TEAM
    }

    private final Reason reason;

    public ReportNotResolvableException(UUID reportId, Reason reason) {
        super("Report " + reportId + " cannot be resolved: " + reason);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
