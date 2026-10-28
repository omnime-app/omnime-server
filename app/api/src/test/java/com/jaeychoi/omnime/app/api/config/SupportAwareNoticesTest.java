package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.admin.report.ClosedReport;
import com.jaeychoi.omnime.domain.admin.report.ReportResolution;
import com.jaeychoi.omnime.domain.support.InMemorySupportCases;
import com.jaeychoi.omnime.domain.support.ReportAction;
import com.jaeychoi.omnime.domain.support.reply.ReplyTemplates;

/** 콘솔에서 답하거나 처리해도 운영 건이 닫히고, 신고한 사람마다 조치에 맞는 정해진 말이 남는다. 원래 알림은 그대로 간다. */
class SupportAwareNoticesTest {

    private static final Instant NOW = Instant.parse("2026-10-28T09:00:00Z");

    private final RecordingCases cases = new RecordingCases();
    private final Map<UUID, String> messages = new LinkedHashMap<>();
    private final ReplyTemplates templates = new ReplyTemplates();
    private final SupportAwareNotices notices = new SupportAwareNotices(
            cases,
            (reportId, body, at) -> messages.putIfAbsent(reportId, body),
            templates,
            Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void closesTheInquiryCaseAndStillSendsTheAnswerPush() {
        List<UUID> pushed = new ArrayList<>();
        UUID inquiry = UUID.randomUUID();

        notices.around((userId, inquiryId, title) -> pushed.add(inquiryId)).answered(UUID.randomUUID(), inquiry, "제목");

        assertThat(cases.answeredInquiries).containsExactly(inquiry);
        assertThat(pushed).containsExactly(inquiry);
    }

    @Test
    void leavesEachReporterTheMessageForTheChosenActionAndClosesTheCaseOnce() {
        List<List<ClosedReport>> pushed = new ArrayList<>();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();

        notices.around(pushed::add)
                .resolved(List.of(
                        new ClosedReport(first, UUID.randomUUID(), ReportResolution.HIDE_TEAM),
                        new ClosedReport(second, UUID.randomUUID(), ReportResolution.HIDE_TEAM)));

        assertThat(messages)
                .containsEntry(first, templates.reporterOnConfirm(ReportAction.HIDE_TEAM))
                .containsEntry(second, templates.reporterOnConfirm(ReportAction.HIDE_TEAM));
        assertThat(cases.resolvedReports).containsExactly(first);
        assertThat(pushed).hasSize(1);
    }

    @Test
    void aDismissalLeavesTheDismissalMessage() {
        UUID report = UUID.randomUUID();

        notices.around(closed -> {})
                .resolved(List.of(new ClosedReport(report, UUID.randomUUID(), ReportResolution.NONE)));

        assertThat(messages).containsEntry(report, templates.reporterOnDismiss());
    }

    /** 콘솔 쪽 닫기만 기록한다. 나머지는 공용 가짜 저장소 그대로. */
    private static final class RecordingCases extends InMemorySupportCases {
        final List<UUID> answeredInquiries = new ArrayList<>();
        final List<UUID> resolvedReports = new ArrayList<>();

        @Override
        public boolean closeForAnsweredInquiry(UUID inquiryId, Instant at) {
            return answeredInquiries.add(inquiryId);
        }

        @Override
        public boolean closeForResolvedReport(UUID reportId, Instant at) {
            return resolvedReports.add(reportId);
        }
    }
}
