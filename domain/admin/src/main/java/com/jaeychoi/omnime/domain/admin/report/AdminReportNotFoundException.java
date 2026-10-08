package com.jaeychoi.omnime.domain.admin.report;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 그런 신고가 없다. HTTP 404. */
public class AdminReportNotFoundException extends DomainException {

    public AdminReportNotFoundException(UUID reportId) {
        super("Report not found: " + reportId);
    }
}
