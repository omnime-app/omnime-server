package com.jaeychoi.omnime.app.api.config;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.inquiry.InquiryAnswerNotices;
import com.jaeychoi.omnime.domain.admin.report.ClosedReport;
import com.jaeychoi.omnime.domain.admin.report.ReportResolution;
import com.jaeychoi.omnime.domain.admin.report.ReporterNotices;
import com.jaeychoi.omnime.domain.support.ReportAction;
import com.jaeychoi.omnime.domain.support.SupportCases;
import com.jaeychoi.omnime.domain.support.reply.ReplyTemplates;
import com.jaeychoi.omnime.domain.support.reply.ReporterMessages;

import lombok.RequiredArgsConstructor;

/**
 * 콘솔과 운영 채널이 같은 건을 두 번 처리하지 않게 한다. 문의에 답했거나 신고를 처리하면(어느 길이든) 같은 트랜잭션에서
 * <ul>
 *   <li>열린 운영 건을 닫는다 — 그 뒤 운영 채널의 버튼은 "이미 처리됐어요"가 된다. 버튼으로 실행 중인 건은 버튼이 닫는다
 *   <li>신고한 사람마다 조치에 맞는 정해진 말을 남긴다(앱의 문의·신고함이 나오면 보인다)
 * </ul>
 * 그리고 원래 알림을 그대로 보낸다.
 */
@RequiredArgsConstructor
final class SupportAwareNotices {

    private final SupportCases cases;
    private final ReporterMessages reporterMessages;
    private final ReplyTemplates templates;
    private final Clock clock;

    InquiryAnswerNotices around(InquiryAnswerNotices pushes) {
        return (UUID userId, UUID inquiryId, String title) -> {
            cases.closeForAnsweredInquiry(inquiryId, clock.instant());
            pushes.answered(userId, inquiryId, title);
        };
    }

    ReporterNotices around(ReporterNotices pushes) {
        return (List<ClosedReport> closed) -> {
            closed.forEach(report ->
                    reporterMessages.record(report.reportId(), messageFor(report.resolution()), clock.instant()));
            closed.stream()
                    .findFirst()
                    .ifPresent(first -> cases.closeForResolvedReport(first.reportId(), clock.instant()));
            pushes.resolved(closed);
        };
    }

    private String messageFor(ReportResolution resolution) {
        return switch (resolution) {
            case SUSPEND_USER -> templates.reporterOnConfirm(ReportAction.SUSPEND_USER);
            case HIDE_TEAM -> templates.reporterOnConfirm(ReportAction.HIDE_TEAM);
            case NONE -> templates.reporterOnDismiss();
        };
    }
}
