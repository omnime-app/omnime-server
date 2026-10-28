package com.jaeychoi.omnime.app.api.config;

import java.time.Clock;

import com.jaeychoi.omnime.domain.inquiry.Inquiry;
import com.jaeychoi.omnime.domain.inquiry.InquiryIntake;
import com.jaeychoi.omnime.domain.moderation.report.Report;
import com.jaeychoi.omnime.domain.moderation.report.ReportIntake;
import com.jaeychoi.omnime.domain.support.intake.NewInquiry;
import com.jaeychoi.omnime.domain.support.intake.NewReport;
import com.jaeychoi.omnime.domain.support.intake.OpenSupportCase;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 문의·신고 접수를 운영 건으로 잇는다. <b>넘기다 실패해도 접수는 실패하지 않는다</b> — 사용자의 글은 이미 저장됐고 콘솔에서 보인다. 실패는
 * {@code ERROR}로 남겨 운영 채널의 서버 에러 알림으로 닿게 한다.
 */
@Slf4j
@RequiredArgsConstructor
final class SupportIntakes {

    private final OpenSupportCase open;
    /** 문의는 접수와 같은 요청 안에서 건을 연다 — 지금이 곧 접수한 때다. 문의 id는 무작위 UUID라 때를 담지 않는다. */
    private final Clock clock;

    InquiryIntake inquiries() {
        return inquiry -> {
            try {
                open.forInquiry(newInquiry(inquiry));
            } catch (RuntimeException failure) {
                log.error("could not open a support case for inquiry {}", inquiry.id(), failure);
            }
        };
    }

    ReportIntake reports() {
        return report -> {
            try {
                open.forReport(newReport(report));
            } catch (RuntimeException failure) {
                log.error("could not open a support case for report {}", report.id(), failure);
            }
        };
    }

    private NewInquiry newInquiry(Inquiry inquiry) {
        return new NewInquiry(inquiry.id(), inquiry.userId(), inquiry.category().name(), clock.instant());
    }

    private static NewReport newReport(Report report) {
        return new NewReport(report.targetType().name(), report.targetId(), report.reporterId(), report.createdAt());
    }
}
