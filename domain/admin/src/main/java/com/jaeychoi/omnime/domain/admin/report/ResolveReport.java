package com.jaeychoi.omnime.domain.admin.report;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;
import com.jaeychoi.omnime.domain.admin.suspension.SuspendUser;
import com.jaeychoi.omnime.domain.admin.team.ModerateTeam;

import lombok.RequiredArgsConstructor;

/**
 * 신고를 처리한다(OPERATOR 이상) — 사용자 정지({@code SUSPEND_USER}, 책임자에게), 모임 숨김({@code HIDE_TEAM}, 대상이 속한 모임에), 문제
 * 없음({@code NONE}). 한 트랜잭션에서 조치하고 <b>같은 대상의 처리 대기 신고를 모두 닫는다.</b> 커밋된 뒤 신고한 사람마다 "신고를
 * 처리했어요."가 한 번 간다.
 *
 * <p><b>한 번만 처리하고 한 번만 알린다.</b> 처리 대기가 아닌 신고는 다시 처리하지 않고(409), 닫기는 처리 대기인 줄만 바꾸는 조건부 쓰기다 —
 * 두 운영자가 같이 눌러도 한쪽만 닫고 한쪽만 알린다. 알림 장부 키가 신고 하나라 두 번째 안전망이 된다.
 *
 * <p>조치마다 그 조치의 감사 로그(SUSPEND_USER·HIDE_TEAM)가 함께 남고, 처리 자체는 {@code RESOLVE_REPORT}로 남는다(detail에 조치와 닫은 수).
 */
@RequiredArgsConstructor
public class ResolveReport {

    private final AdminReportRepository reports;
    private final SuspendUser suspendUser;
    private final ModerateTeam moderateTeam;
    private final ReporterNotices notices;
    private final RecordAdminAction audit;
    private final Clock clock;

    /**
     * @param suspendUntil 정지면 풀리는 때. 비우면 풀 때까지
     * @param note 정지면 그 까닭(사용자에게 보이지 않는다). 비우면 신고 사유로 적는다
     * @return 닫은 신고 수
     * @throws AdminReportNotFoundException 없는 신고다(404)
     * @throws ReportNotResolvableException 이미 처리했거나(409) 모임이 없는 대상에 모임 숨김을 골랐다(400)
     */
    @Transactional
    public int resolve(
            UUID adminId, UUID reportId, ReportResolution action, Instant suspendUntil, String note, String ip) {
        ReportRef report = reports.find(reportId).orElseThrow(() -> new AdminReportNotFoundException(reportId));
        if (!report.pending()) {
            throw new ReportNotResolvableException(reportId, ReportNotResolvableException.Reason.ALREADY_RESOLVED);
        }
        switch (action) {
            case SUSPEND_USER -> suspendUser.suspend(
                    adminId,
                    report.subjectUserId(),
                    suspendUntil,
                    note == null || note.isBlank() ? "신고 처리: " + report.reason() : note,
                    ip);
            case HIDE_TEAM -> {
                if (report.teamId() == null) {
                    throw new ReportNotResolvableException(reportId, ReportNotResolvableException.Reason.NO_TEAM);
                }
                moderateTeam.hide(adminId, report.teamId(), ip);
            }
            case NONE -> {}
        }
        List<ClosedReport> closed =
                reports.closePending(report.targetType(), report.targetId(), action, adminId, clock.instant());
        if (closed.isEmpty()) {
            throw new ReportNotResolvableException(reportId, ReportNotResolvableException.Reason.ALREADY_RESOLVED);
        }
        audit.record(
                adminId,
                AdminAuditAction.RESOLVE_REPORT,
                GetAdminReport.TARGET_TYPE,
                reportId,
                ip,
                "action=" + action + " closed=" + closed.size());
        notices.resolved(closed);
        return closed.size();
    }
}
