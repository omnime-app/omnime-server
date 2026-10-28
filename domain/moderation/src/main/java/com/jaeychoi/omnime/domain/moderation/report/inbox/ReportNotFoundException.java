package com.jaeychoi.omnime.domain.moderation.report.inbox;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 다른 사람의 신고를 가리킨 경우도 이것이다. 있는지 알려 주지 않는다. HTTP 404. */
public class ReportNotFoundException extends DomainException {

    public ReportNotFoundException(UUID id) {
        super("Report not found: " + id);
    }
}
