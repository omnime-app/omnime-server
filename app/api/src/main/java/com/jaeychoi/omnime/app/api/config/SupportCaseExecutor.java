package com.jaeychoi.omnime.app.api.config;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.inquiry.AnswerInquiry;
import com.jaeychoi.omnime.domain.admin.inquiry.InquiryAnswerOrigin;
import com.jaeychoi.omnime.domain.admin.report.ReportResolution;
import com.jaeychoi.omnime.domain.admin.report.ResolveReport;
import com.jaeychoi.omnime.domain.notification.NotificationCategory;
import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;
import com.jaeychoi.omnime.domain.support.CaseKind;
import com.jaeychoi.omnime.domain.support.ReportAction;
import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.decide.CaseExecutor;
import com.jaeychoi.omnime.domain.support.decide.CaseRecipients;
import com.jaeychoi.omnime.domain.support.decide.Operator;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 운영 채널의 버튼이 고른 일을 콘솔과 같은 길로 한다 — 문의 답은 {@link AnswerInquiry}, 신고 처리는 {@link ResolveReport}. 거기서 다시 하는
 * 검사(이미 답함·이미 처리함)와 감사 로그·알림이 그대로 걸린다. 감사 로그의 IP 칸에는 {@value #OPS_ORIGIN}이 남아 운영 채널에서 한 일임을
 * 가른다.
 */
@Slf4j
@RequiredArgsConstructor
final class SupportCaseExecutor implements CaseExecutor {

    static final String OPS_ORIGIN = "ops";
    static final String INQUIRY_PROGRESS_TITLE = "문의를 확인하고 있어요";
    static final String REPORT_PROGRESS_TITLE = "신고를 확인하고 있어요";

    private final AnswerInquiry answerInquiry;
    private final ResolveReport resolveReport;
    private final CaseRecipients recipients;
    private final SendPushNotification push;
    private final Clock clock;

    @Override
    public void answerInquiry(SupportCase supportCase, Operator operator, String text) {
        UUID inquiryId = supportCase.inquiryId().orElseThrow(() -> new IllegalArgumentException("not an inquiry case"));
        answerInquiry.answer(operator.adminId(), inquiryId, text, OPS_ORIGIN, InquiryAnswerOrigin.OPS);
    }

    @Override
    public void answerAutomatically(SupportCase supportCase, String text) {
        UUID inquiryId = supportCase.inquiryId().orElseThrow(() -> new IllegalArgumentException("not an inquiry case"));
        answerInquiry.answerAutomatically(inquiryId, text);
    }

    @Override
    public void resolveReport(
            SupportCase supportCase, Operator operator, ReportAction action, Optional<Integer> suspendDays) {
        SupportCase.ReportTarget target =
                supportCase.target().orElseThrow(() -> new IllegalArgumentException("not a report case"));
        UUID reportId = recipients
                .anyPendingReport(target)
                .orElseThrow(() -> new IllegalStateException("no pending report on the target"));
        Instant until = suspendDays
                .map(days -> clock.instant().plus(Duration.ofDays(days)))
                .orElse(null);
        resolveReport.resolve(operator.adminId(), reportId, resolutionOf(action), until, null, OPS_ORIGIN);
    }

    /**
     * 중간 안내는 알림 한 통이다. 본문은 문의 제목 인용뿐이고 안내 글 자체는 싣지 않는다 — 잠금 화면에도 보인다. 안내 글은 건에 남는다. 정지된
     * 계정에도 간다(문의 답 알림과 같은 까닭).
     */
    @Override
    public void sendProgressNote(SupportCase supportCase, String text) {
        NotificationKey key = NotificationKey.supportProgress(supportCase.id(), supportCase.progressNotes() + 1);
        if (supportCase.kind() == CaseKind.INQUIRY) {
            UUID inquiryId = supportCase.inquiryId().orElseThrow();
            String title = recipients.inquiryTitle(inquiryId).orElse("");
            PushNotification notice = new PushNotification(
                    INQUIRY_PROGRESS_TITLE,
                    new QuotedTitle(title).quoted(),
                    Map.of("type", "inquiry_progress", "inquiryId", inquiryId.toString()));
            sendQuietly(() ->
                    push.sendEvenIfSuspended(supportCase.ownerId(), NotificationCategory.MODERATION, key, notice));
            return;
        }
        List<UUID> reporters = recipients.pendingReporters(supportCase.target().orElseThrow());
        PushNotification notice = new PushNotification(REPORT_PROGRESS_TITLE, "", Map.of("type", "report_progress"));
        reporters.forEach(
                reporter -> sendQuietly(() -> push.send(reporter, NotificationCategory.MODERATION, key, notice)));
    }

    private static ReportResolution resolutionOf(ReportAction action) {
        return switch (action) {
            case SUSPEND_USER -> ReportResolution.SUSPEND_USER;
            case HIDE_TEAM -> ReportResolution.HIDE_TEAM;
            case NONE -> ReportResolution.NONE;
        };
    }

    private static void sendQuietly(Runnable send) {
        try {
            send.run();
        } catch (RuntimeException failed) {
            log.warn("support progress push failed: {}", failed.toString());
        }
    }
}
