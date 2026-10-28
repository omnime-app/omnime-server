package com.jaeychoi.omnime.app.api.config;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.report.ClosedReport;
import com.jaeychoi.omnime.domain.admin.report.ReporterNotices;
import com.jaeychoi.omnime.domain.notification.NotificationCategory;
import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;
import com.jaeychoi.omnime.support.common.AfterCommit;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 신고한 사람에게 "신고를 처리했어요."(기획 2026-10-08 Q7). 무엇을 했는지·누구를 신고했는지는 싣지 않는다 — 알림 미리보기는 잠금 화면에도
 * 보인다. 갈래는 {@link NotificationCategory#MODERATION}(마스터 스위치만 따른다).
 *
 * <p><b>한 사람에게 한 번.</b> 같은 대상을 두 번 신고했어도(24시간이 지나 따로 접수된 경우) 이번 처리로는 한 통이다 — 그 사람의 첫 신고를
 * 장부 키로 쓴다. 다시 보내지 않는 것은 처리가 처리 대기인 신고만 닫는다는 것(상태 가드)과 장부 키(신고 하나)가 함께 지킨다. 커밋된 뒤에
 * 보낸다.
 *
 * <p>그 첫 신고 id를 알림의 {@code reportId}로도 싣는다 — 앱이 문의·신고함의 그 줄을 연다. 받는 사람마다 자기 신고 id만 간다.
 */
@Slf4j
@RequiredArgsConstructor
final class ReportResolvedPushes implements ReporterNotices {

    static final String TITLE = "Omnime";
    static final String BODY = "신고를 처리했어요.";

    private final SendPushNotification push;
    private final AfterCommit afterCommit;

    @Override
    public void resolved(List<ClosedReport> closed) {
        Map<UUID, UUID> firstReportBy = new LinkedHashMap<>();
        closed.forEach(report -> firstReportBy.putIfAbsent(report.reporterId(), report.reportId()));
        afterCommit.run(() -> firstReportBy.forEach((reporter, reportId) -> {
            PushNotification notice = new PushNotification(
                    TITLE, BODY, Map.of("type", "report_resolved", "reportId", reportId.toString()));
            try {
                push.send(reporter, NotificationCategory.MODERATION, NotificationKey.reportResolved(reportId), notice);
            } catch (RuntimeException failed) {
                log.warn("report resolved push failed: report={}: {}", reportId, failed.toString());
            }
        }));
    }
}
