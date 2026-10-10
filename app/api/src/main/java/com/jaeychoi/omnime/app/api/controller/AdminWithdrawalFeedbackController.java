package com.jaeychoi.omnime.app.api.controller;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.AdminWithdrawalFeedbackApiSpec;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AuthorizeAdminAccess;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.domain.admin.withdrawal.AdminWithdrawalFeedback;
import com.jaeychoi.omnime.domain.admin.withdrawal.GetWithdrawalFeedback;
import com.jaeychoi.omnime.domain.admin.withdrawal.ListWithdrawalFeedback;
import com.jaeychoi.omnime.domain.admin.withdrawal.WithdrawalFeedbackPage;

import lombok.RequiredArgsConstructor;

/**
 * 운영 콘솔의 탈퇴 사유. 읽기만 있고 {@code VIEWER} 이상이다. 목록은 사용자가 쓴 글을 싣지 않고({@code hasDetail}만), 글은 상세에서만
 * 읽는다 — 상세를 열 때 감사 로그(VIEW_WITHDRAWAL_FEEDBACK)가 유스케이스 안에서 남는다(문의와 같다).
 *
 * <p>기간은 다른 운영 지표와 같다 — {@code from}·{@code to}는 시각(ISO-8601)이고 시작은 들고 끝은 들지 않는다. 하루의 경계는 콘솔이
 * 운영자 시간대로 정해 보낸다({@link MetricWindow}).
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/admin/v1/withdrawal-feedback")
public class AdminWithdrawalFeedbackController implements AdminWithdrawalFeedbackApiSpec {

    /** 탈퇴는 하루에 몇 건이라 24시간으로는 비어 보인다. 기간을 주지 않으면 최근 30일. */
    private static final Duration DEFAULT_SPAN = Duration.ofDays(30);

    private final AuthorizeAdminAccess authorize;
    private final ListWithdrawalFeedback listWithdrawalFeedback;
    private final GetWithdrawalFeedback getWithdrawalFeedback;
    private final Clock clock;

    @Override
    @GetMapping
    public WithdrawalFeedbackPage list(
            @AuthenticationPrincipal Jwt admin,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) Integer limit) {
        authorize.require(adminId(admin), AdminRole.VIEWER);
        Instant end = to == null ? clock.instant() : to;
        MetricWindow window = new MetricWindow(from == null ? end.minus(DEFAULT_SPAN) : from, end);
        return listWithdrawalFeedback.list(window, cursor, limit);
    }

    /** 이 조회는 감사 로그를 남긴다. 남기는 자리는 유스케이스 안이다. */
    @Override
    @GetMapping("/{id}")
    public AdminWithdrawalFeedback detail(
            @AuthenticationPrincipal Jwt admin, @PathVariable UUID id, HttpServletRequest request) {
        UUID adminId = adminId(admin);
        authorize.require(adminId, AdminRole.VIEWER);
        return getWithdrawalFeedback.byId(adminId, id, ClientIp.of(request));
    }

    private static UUID adminId(Jwt admin) {
        return UUID.fromString(admin.getSubject());
    }
}
