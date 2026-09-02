package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.AdminUserApiSpec;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AuthorizeAdminAccess;
import com.jaeychoi.omnime.domain.admin.directory.AdminUserCounts;
import com.jaeychoi.omnime.domain.admin.directory.AdminUserDetail;
import com.jaeychoi.omnime.domain.admin.directory.AdminUserIdentity;
import com.jaeychoi.omnime.domain.admin.directory.AdminUserIntegration;
import com.jaeychoi.omnime.domain.admin.directory.AdminUserSummary;
import com.jaeychoi.omnime.domain.admin.directory.GetAdminUser;
import com.jaeychoi.omnime.domain.admin.directory.ListAdminUsers;
import com.jaeychoi.omnime.support.common.CursorPage;

import lombok.RequiredArgsConstructor;

/**
 * 관리 콘솔의 회원 조회. <b>읽기만 있다</b> — 고칠 수 있게 하려면 그때 별도의 유스케이스와 감사 기록이
 * 함께 와야 한다.
 *
 * <p>두 엔드포인트가 등급을 <b>명시적으로</b> 요구한다. 지금은 둘 다 {@code VIEWER} 이상이라 사실상
 * 모든 관리자가 통과하지만, 요구하지 않는 것과 "읽기는 누구나"는 코드에서 구분되어야 등급을 늘리는
 * 날 이 자리를 빠뜨리지 않는다.
 *
 * <p><b>토큰의 등급을 믿지 않고 계정을 다시 읽는다.</b> 이유는 {@link AuthorizeAdminAccess}에 있다 —
 * 개인정보를 여는 경로에서 8시간짜리 토큰을 그대로 믿으면, 정지시킨 관리자가 그 시간 동안 그대로
 * 들어온다.
 *
 * <p><b>내보내기 경로를 두지 않는다.</b> 페이지 상한과 함께, 대량 열람을 구조적으로 막는 자리다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/admin/v1/users")
public class AdminUserController implements AdminUserApiSpec {

    private final AuthorizeAdminAccess authorize;
    private final ListAdminUsers listAdminUsers;
    private final GetAdminUser getAdminUser;

    @Override
    @GetMapping
    public CursorPage<AdminUserSummaryResponse> list(
            @AuthenticationPrincipal Jwt admin,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) Integer size) {
        authorize.require(adminId(admin), AdminRole.VIEWER);

        CursorPage<AdminUserSummary> page = listAdminUsers.list(q, cursor, size);
        return new CursorPage<>(
                page.content().stream().map(AdminUserSummaryResponse::from).toList(),
                page.nextCursor(),
                page.hasNext(),
                page.totalElements());
    }

    /** 이 조회는 감사 로그를 남긴다. 남기는 자리는 유스케이스 안이다 — 컨트롤러를 하나 더 만들어도 함께 남는다. */
    @Override
    @GetMapping("/{id}")
    public AdminUserDetailResponse detail(
            @AuthenticationPrincipal Jwt admin, @PathVariable UUID id, HttpServletRequest request) {
        UUID adminId = adminId(admin);
        authorize.require(adminId, AdminRole.VIEWER);

        return AdminUserDetailResponse.from(getAdminUser.byId(adminId, id, ClientIp.of(request)));
    }

    private static UUID adminId(Jwt admin) {
        return UUID.fromString(admin.getSubject());
    }

    public record AdminUserSummaryResponse(
            UUID id,
            String nickname,
            String maskedEmail,
            List<String> providers,
            Instant createdAt,
            Instant lastActiveAt,
            long scheduleCount,
            long integrationCount) {

        static AdminUserSummaryResponse from(AdminUserSummary summary) {
            return new AdminUserSummaryResponse(
                    summary.id(),
                    summary.nickname(),
                    summary.maskedEmail(),
                    summary.providers(),
                    summary.createdAt(),
                    summary.lastActiveAt(),
                    summary.scheduleCount(),
                    summary.integrationCount());
        }
    }

    public record AdminUserDetailResponse(
            UUID id,
            String nickname,
            String timezone,
            Instant createdAt,
            String maskedEmail,
            List<String> providers,
            List<IdentityResponse> identities,
            String automationMode,
            Double minimumConfidence,
            boolean pushEnabled,
            List<IntegrationResponse> integrations,
            List<String> calendarSyncProviders,
            AdminUserCounts counts) {

        static AdminUserDetailResponse from(AdminUserDetail detail) {
            return new AdminUserDetailResponse(
                    detail.id(),
                    detail.nickname(),
                    detail.timezone(),
                    detail.createdAt(),
                    detail.maskedEmail(),
                    detail.providers(),
                    detail.identities().stream().map(IdentityResponse::from).toList(),
                    detail.automationMode(),
                    detail.minimumConfidence(),
                    detail.pushEnabled(),
                    detail.integrations().stream()
                            .map(IntegrationResponse::from)
                            .toList(),
                    detail.calendarSyncProviders(),
                    detail.counts());
        }
    }

    public record IdentityResponse(String provider, String maskedEmail, Instant connectedAt) {

        static IdentityResponse from(AdminUserIdentity identity) {
            return new IdentityResponse(identity.provider(), identity.maskedEmail(), identity.connectedAt());
        }
    }

    public record IntegrationResponse(String providerKey, Instant connectedAt, long roomCount, boolean needsReconsent) {

        static IntegrationResponse from(AdminUserIntegration integration) {
            return new IntegrationResponse(
                    integration.providerKey(),
                    integration.connectedAt(),
                    integration.roomCount(),
                    integration.needsReconsent());
        }
    }
}
