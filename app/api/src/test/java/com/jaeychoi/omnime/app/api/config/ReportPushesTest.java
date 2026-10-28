package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.admin.report.ClosedReport;
import com.jaeychoi.omnime.domain.admin.report.ReportResolution;
import com.jaeychoi.omnime.domain.notification.InMemoryActiveUsers;
import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PushDelivery;
import com.jaeychoi.omnime.domain.notification.PushDeliveryLedger;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;
import com.jaeychoi.omnime.domain.support.CaseKind;
import com.jaeychoi.omnime.domain.support.CaseState;
import com.jaeychoi.omnime.domain.support.CaseTopic;
import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.decide.CaseRecipients;
import com.jaeychoi.omnime.domain.support.decide.PendingReporter;

/**
 * 신고한 사람에게 가는 두 알림(중간 안내·처리함)은 <b>받는 사람마다 자기 신고 id</b>를 싣는다 — 앱이 문의·신고함의 그 줄을 연다. 남의 신고
 * id는 실리지 않고, 보이는 글은 그대로다.
 */
class ReportPushesTest {

    private static final Instant NOW = Instant.parse("2026-10-28T09:00:00Z");

    private final UUID first = UUID.randomUUID();
    private final UUID second = UUID.randomUUID();
    private final UUID firstReport = UUID.randomUUID();
    private final UUID firstLaterReport = UUID.randomUUID();
    private final UUID secondReport = UUID.randomUUID();
    private final List<Sent> sent = new ArrayList<>();
    private final InMemoryActiveUsers active =
            new InMemoryActiveUsers().with(first).with(second);

    @Test
    void theResolvedNoticeCarriesEachReportersOwnFirstReport() {
        ReportResolvedPushes pushes = new ReportResolvedPushes(sender(), Runnable::run);

        pushes.resolved(List.of(
                new ClosedReport(firstReport, first, ReportResolution.NONE),
                new ClosedReport(secondReport, second, ReportResolution.NONE),
                new ClosedReport(firstLaterReport, first, ReportResolution.NONE)));

        assertThat(sent)
                .containsExactly(
                        new Sent(
                                first,
                                "Omnime",
                                "신고를 처리했어요.",
                                Map.of("type", "report_resolved", "reportId", firstReport.toString())),
                        new Sent(
                                second,
                                "Omnime",
                                "신고를 처리했어요.",
                                Map.of("type", "report_resolved", "reportId", secondReport.toString())));
    }

    @Test
    void theProgressNoticeCarriesEachReportersOwnFirstPendingReport() {
        CaseRecipients recipients = new CaseRecipients() {
            @Override
            public List<PendingReporter> pendingReporters(SupportCase.ReportTarget target) {
                return List.of(new PendingReporter(first, firstReport), new PendingReporter(second, secondReport));
            }

            @Override
            public Optional<UUID> anyPendingReport(SupportCase.ReportTarget target) {
                return Optional.of(firstReport);
            }

            @Override
            public Optional<String> inquiryTitle(UUID inquiryId) {
                return Optional.empty();
            }
        };
        SupportCaseExecutor executor =
                new SupportCaseExecutor(null, null, recipients, sender(), Clock.fixed(NOW, ZoneOffset.UTC));

        executor.sendProgressNote(reportCase(), "확인하고 있어요");

        assertThat(sent)
                .containsExactly(
                        new Sent(
                                first,
                                "신고를 확인하고 있어요",
                                "",
                                Map.of("type", "report_progress", "reportId", firstReport.toString())),
                        new Sent(
                                second,
                                "신고를 확인하고 있어요",
                                "",
                                Map.of("type", "report_progress", "reportId", secondReport.toString())));
    }

    private static SupportCase reportCase() {
        return new SupportCase(
                UUID.randomUUID(),
                CaseKind.REPORT,
                Optional.empty(),
                Optional.of(new SupportCase.ReportTarget("TEAM", UUID.randomUUID())),
                UUID.randomUUID(),
                CaseState.AWAITING,
                1,
                CaseTopic.REPORT,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                0,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                NOW);
    }

    private SendPushNotification sender() {
        return new SendPushNotification(
                active,
                (userId, category) -> true,
                new Ledger(),
                (userId, notification) -> {
                    sent.add(Sent.of(userId, notification));
                    return new PushDelivery(1, 1);
                },
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private record Sent(UUID user, String title, String body, Map<String, String> data) {

        static Sent of(UUID user, PushNotification notification) {
            return new Sent(user, notification.title(), notification.body(), notification.data());
        }
    }

    private static final class Ledger implements PushDeliveryLedger {

        private final Set<String> claimed = new HashSet<>();

        @Override
        public boolean claim(UUID userId, NotificationKey key, Instant now) {
            return claimed.add(userId + "|" + key.value());
        }

        @Override
        public void release(UUID userId, NotificationKey key) {
            claimed.remove(userId + "|" + key.value());
        }

        @Override
        public void forgetSentBefore(Instant threshold) {}
    }
}
