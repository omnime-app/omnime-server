package com.jaeychoi.omnime.app.api.controller;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.AdminReportApiSpec;
import com.jaeychoi.omnime.domain.admin.AdminPageRequest;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AuthorizeAdminAccess;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.domain.admin.ops.AdminSupportCase;
import com.jaeychoi.omnime.domain.admin.ops.GetAdminSupportCase;
import com.jaeychoi.omnime.domain.admin.report.AdminReportDetail;
import com.jaeychoi.omnime.domain.admin.report.AdminReportOriginal;
import com.jaeychoi.omnime.domain.admin.report.AdminReportPage;
import com.jaeychoi.omnime.domain.admin.report.GetAdminReport;
import com.jaeychoi.omnime.domain.admin.report.GetModerationStats;
import com.jaeychoi.omnime.domain.admin.report.ListAdminReports;
import com.jaeychoi.omnime.domain.admin.report.ModerationStats;
import com.jaeychoi.omnime.domain.admin.report.ReportResolution;
import com.jaeychoi.omnime.domain.admin.report.ResolveReport;

import lombok.RequiredArgsConstructor;

/**
 * 운영 콘솔의 신고함 — 목록·상세(가림)는 {@code VIEWER}, 원문 보기와 처리는 {@code OPERATOR} 이상. 원문 보기와 처리는 감사 로그를 남긴다
 * (유스케이스 안). 처리 목표는 접수 뒤 24시간 안이다(기획 2026-10-08 Q5) — 목록의 {@code waitingSeconds}가 그것을 잰다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/admin/v1/reports")
public class AdminReportController implements AdminReportApiSpec {

    private final AuthorizeAdminAccess authorize;
    private final ListAdminReports listAdminReports;
    private final GetAdminReport getAdminReport;
    private final ResolveReport resolveReport;
    private final GetModerationStats getModerationStats;
    private final GetAdminSupportCase getAdminSupportCase;
    private final Clock clock;

    @Override
    @GetMapping
    public AdminReportPage list(
            @AuthenticationPrincipal Jwt admin,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(required = false) Integer size) {
        authorize.require(adminId(admin), AdminRole.VIEWER);
        return listAdminReports.list(status, new AdminPageRequest(page, size));
    }

    /** 기간을 주지 않으면 최근 7일. 신고·차단은 하루에 몇 건이라 24시간으로는 비어 보인다. */
    @Override
    @GetMapping("/stats")
    public ModerationStats stats(
            @AuthenticationPrincipal Jwt admin,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        authorize.require(adminId(admin), AdminRole.VIEWER);
        Instant end = to == null ? clock.instant() : to;
        return getModerationStats.of(new MetricWindow(from == null ? end.minus(Duration.ofDays(7)) : from, end));
    }

    @Override
    @GetMapping("/{id}")
    public AdminReportDetail detail(@AuthenticationPrincipal Jwt admin, @PathVariable UUID id) {
        authorize.require(adminId(admin), AdminRole.VIEWER);
        return getAdminReport.detail(id);
    }

    /** 이 신고의 운영 건 — 처리 대기면 대상의 열린 건, 처리했으면 그 신고를 닫은 건. 등급은 상세와 같다(VIEWER 이상). */
    @Override
    @GetMapping("/{id}/support-case")
    public AdminSupportCase supportCase(@AuthenticationPrincipal Jwt admin, @PathVariable UUID id) {
        authorize.require(adminId(admin), AdminRole.VIEWER);
        return getAdminSupportCase.ofReport(id);
    }

    @Override
    @GetMapping("/{id}/original")
    public AdminReportOriginal original(
            @AuthenticationPrincipal Jwt admin, @PathVariable UUID id, HttpServletRequest request) {
        UUID adminId = adminId(admin);
        authorize.require(adminId, AdminRole.OPERATOR);
        return getAdminReport.original(adminId, id, ClientIp.of(request));
    }

    @Override
    @PostMapping("/{id}/resolve")
    public ResolveResponse resolve(
            @AuthenticationPrincipal Jwt admin,
            @PathVariable UUID id,
            @Valid @RequestBody ResolveRequest request,
            HttpServletRequest httpRequest) {
        UUID adminId = adminId(admin);
        authorize.require(adminId, AdminRole.OPERATOR);
        int closed = resolveReport.resolve(
                adminId, id, request.action(), request.suspendUntil(), request.note(), ClientIp.of(httpRequest));
        return new ResolveResponse(closed, getAdminReport.detail(id));
    }

    private static UUID adminId(Jwt admin) {
        return UUID.fromString(admin.getSubject());
    }

    /**
     * @param action {@code SUSPEND_USER}(책임자 정지)·{@code HIDE_TEAM}(대상이 속한 모임 숨김)·{@code NONE}(문제 없음으로 닫기)
     * @param suspendUntil 정지면 풀리는 때. 비우면 풀 때까지
     * @param note 정지면 그 까닭(500자까지, 사용자에게 보이지 않는다). 비우면 신고 사유로 적는다
     */
    public record ResolveRequest(
            @NotNull ReportResolution action, Instant suspendUntil, @Size(max = 500) String note) {}

    /** @param closed 함께 닫은 같은 대상의 신고 수(이 신고 포함) */
    public record ResolveResponse(int closed, AdminReportDetail report) {}
}
