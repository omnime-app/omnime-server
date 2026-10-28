package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.admin.report.ClosedReport;
import com.jaeychoi.omnime.domain.admin.report.ReportResolution;
import com.jaeychoi.omnime.domain.support.CaseDecision;
import com.jaeychoi.omnime.domain.support.CaseState;
import com.jaeychoi.omnime.domain.support.ReportAction;
import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.SupportCases;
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

    private static final class RecordingCases implements SupportCases {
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

        @Override
        public Optional<SupportCase> find(UUID id) {
            return Optional.empty();
        }

        @Override
        public boolean open(SupportCase supportCase) {
            return false;
        }

        @Override
        public Optional<SupportCase> findOpenReport(SupportCase.ReportTarget target) {
            return Optional.empty();
        }

        @Override
        public int inquiriesOpenedSince(UUID ownerId, Instant since) {
            return 0;
        }

        @Override
        public boolean transition(UUID id, CaseState from, int expectedVersion, CaseState to) {
            return false;
        }

        @Override
        public boolean close(UUID id, CaseState to, CaseDecision decision, UUID operatorId, Instant at) {
            return false;
        }

        @Override
        public boolean revertToAwaiting(UUID id) {
            return false;
        }

        @Override
        public List<SupportCase> claimForTriage(int limit, Instant at, Instant staleBefore) {
            return List.of();
        }

        @Override
        public int triageAttempts(UUID caseId) {
            return 0;
        }

        @Override
        public boolean completeTriage(
                UUID caseId,
                CaseState to,
                com.jaeychoi.omnime.domain.support.CaseTopic topic,
                Optional<String> opsReason,
                Optional<com.jaeychoi.omnime.domain.support.CaseProposal> proposal,
                Optional<String> replyOnConfirm,
                Optional<String> replyOnDismiss,
                Instant at) {
            return false;
        }

        @Override
        public int autoRepliesSince(UUID ownerId, Instant since) {
            return 0;
        }

        @Override
        public List<SupportCase> claimUnposted(int limit, Instant at) {
            return List.of();
        }

        @Override
        public void recordOpsMessage(UUID caseId, String messageRef) {}

        @Override
        public Optional<String> opsMessage(UUID caseId) {
            return Optional.empty();
        }

        @Override
        public boolean recordProgressNote(UUID caseId, String body, UUID operatorId, Instant at, int max) {
            return false;
        }
    }
}
