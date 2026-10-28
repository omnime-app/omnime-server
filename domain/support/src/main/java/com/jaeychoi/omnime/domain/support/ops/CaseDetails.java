package com.jaeychoi.omnime.domain.support.ops;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.support.SupportCase;

/** 운영 채널에 보일 건의 내용. 문의·신고 모듈의 것을 조립(app:api)이 옮겨 준다. */
public interface CaseDetails {

    Optional<Inquiry> inquiry(UUID inquiryId);

    Optional<Report> report(SupportCase.ReportTarget target);

    /** @param category 사용자가 고른 종류의 이름 */
    record Inquiry(String title, String content, String category, Instant receivedAt) {}

    /**
     * @param reasons 기다리는 신고의 사유별 수
     * @param reporters 기다리는 신고를 낸 사람 수
     */
    record Report(Map<String, Long> reasons, int reporters, Instant firstReportedAt) {}
}
