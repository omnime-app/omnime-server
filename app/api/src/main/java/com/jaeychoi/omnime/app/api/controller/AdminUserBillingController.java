package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.AdminUserBillingApiSpec;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AuthorizeAdminAccess;
import com.jaeychoi.omnime.domain.admin.billing.GrantUserEntitlement;
import com.jaeychoi.omnime.domain.admin.billing.RevokeUserEntitlement;
import com.jaeychoi.omnime.domain.admin.directory.GetAdminUser;
import com.jaeychoi.omnime.domain.billing.GetUserBillingOverview;
import com.jaeychoi.omnime.domain.billing.UserBillingOverview;
import com.jaeychoi.omnime.domain.billing.grant.EntitlementGrant;
import com.jaeychoi.omnime.domain.billing.notification.StoreNotificationRecord;
import com.jaeychoi.omnime.domain.billing.notification.SubscriptionState;
import com.jaeychoi.omnime.domain.billing.purchase.StorePurchase;

import lombok.RequiredArgsConstructor;

/**
 * 관리 콘솔의 회원 결제. 결제 문의("샀는데 안 돼요", "해지했는데 돈이 나갔어요")에 답하는 자리다 — 지금 요금제만이
 * 아니라 거래, 구독 상태(해지 예정·결제 실패 유예), Apple 알림 이력을 함께 준다.
 *
 * <p>읽기는 {@code VIEWER}, 권한을 주고 거두는 것은 {@code OPERATOR} 이상이다. 주고 거두는 쪽은 유스케이스 안에서
 * 감사 기록을 남긴다.
 *
 * <p><b>환불은 여기서 하지 않는다.</b> 환불은 Apple이 받고 Apple이 정한다(reportaproblem.apple.com). 결과는 Apple
 * 알림으로 와서 거래에 반영된다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/admin/v1/users/{id}/billing")
public class AdminUserBillingController implements AdminUserBillingApiSpec {

    private final AuthorizeAdminAccess authorize;
    private final GetUserBillingOverview getUserBillingOverview;
    private final GrantUserEntitlement grantUserEntitlement;
    private final RevokeUserEntitlement revokeUserEntitlement;
    private final GetAdminUser getAdminUser;

    @Override
    @GetMapping
    public AdminUserBillingResponse overview(@AuthenticationPrincipal Jwt admin, @PathVariable UUID id) {
        authorize.require(adminId(admin), AdminRole.VIEWER);
        // 없는 회원도 "무료, 산 것 없음"으로 답하던 것을 404로 — 회원 상세와 같게.
        getAdminUser.requireExists(id);
        return AdminUserBillingResponse.from(getUserBillingOverview.of(id));
    }

    @Override
    @PostMapping("/grants")
    public AdminUserBillingResponse grant(
            @AuthenticationPrincipal Jwt admin,
            @PathVariable UUID id,
            @Valid @RequestBody GrantRequest request,
            HttpServletRequest http) {
        UUID adminId = adminId(admin);
        authorize.require(adminId, AdminRole.OPERATOR);
        getAdminUser.requireExists(id);

        grantUserEntitlement.grant(
                adminId, id, request.entitlement(), request.endsAt(), request.reason(), ClientIp.of(http));
        return AdminUserBillingResponse.from(getUserBillingOverview.of(id));
    }

    @Override
    @DeleteMapping("/grants/{grantId}")
    public AdminUserBillingResponse revoke(
            @AuthenticationPrincipal Jwt admin,
            @PathVariable UUID id,
            @PathVariable UUID grantId,
            HttpServletRequest http) {
        UUID adminId = adminId(admin);
        authorize.require(adminId, AdminRole.OPERATOR);

        revokeUserEntitlement.revoke(adminId, id, grantId, ClientIp.of(http));
        return AdminUserBillingResponse.from(getUserBillingOverview.of(id));
    }

    private static UUID adminId(Jwt admin) {
        return UUID.fromString(admin.getSubject());
    }

    /**
     * @param entitlement {@code PLUS} 또는 {@code AD_FREE}
     * @param endsAt 언제까지. 지금부터 1년 안이어야 한다
     * @param reason 왜 주는지. 나중에 "이 사람은 왜 Plus인가"에 답할 곳이 이것뿐이다
     */
    public record GrantRequest(
            @NotBlank String entitlement, @NotNull Instant endsAt, @NotBlank @Size(max = 500) String reason) {}

    public record AdminUserBillingResponse(
            String plan,
            String source,
            Instant expiresAt,
            boolean adFree,
            List<PurchaseResponse> purchases,
            List<SubscriptionResponse> subscriptions,
            List<GrantResponse> grants,
            List<NotificationResponse> notifications) {

        static AdminUserBillingResponse from(UserBillingOverview overview) {
            return new AdminUserBillingResponse(
                    overview.plan().plan().key(),
                    overview.plan().source().name(),
                    overview.plan().expiresAt(),
                    overview.plan().adFree(),
                    overview.purchases().stream().map(PurchaseResponse::from).toList(),
                    overview.subscriptions().stream()
                            .map(SubscriptionResponse::from)
                            .toList(),
                    overview.grants().stream().map(GrantResponse::from).toList(),
                    overview.notifications().stream()
                            .map(NotificationResponse::from)
                            .toList());
        }
    }

    /** 결제 한 번. 구독은 갱신마다 하나씩 는다. {@code environment}가 SANDBOX면 TestFlight 구매다. */
    public record PurchaseResponse(
            String transactionId,
            String originalTransactionId,
            String productId,
            String entitlement,
            String environment,
            Instant purchasedAt,
            Instant expiresAt,
            Instant revokedAt,
            boolean freeTrial) {

        static PurchaseResponse from(StorePurchase purchase) {
            return new PurchaseResponse(
                    purchase.transactionId(),
                    purchase.originalTransactionId(),
                    purchase.productId(),
                    purchase.entitlement().name(),
                    purchase.environment().name(),
                    purchase.purchasedAt(),
                    purchase.expiresAt(),
                    purchase.revokedAt(),
                    purchase.freeTrial());
        }
    }

    /** 구독 하나의 앞날. {@code autoRenew}가 거짓이면 해지 예정이다. */
    public record SubscriptionResponse(String originalTransactionId, boolean autoRenew, Instant gracePeriodExpiresAt) {

        static SubscriptionResponse from(SubscriptionState state) {
            return new SubscriptionResponse(
                    state.originalTransactionId(), state.autoRenew(), state.gracePeriodExpiresAt());
        }
    }

    public record GrantResponse(
            UUID id,
            String entitlement,
            Instant startsAt,
            Instant endsAt,
            String reason,
            UUID grantedBy,
            Instant revokedAt) {

        static GrantResponse from(EntitlementGrant grant) {
            return new GrantResponse(
                    grant.id(),
                    grant.entitlement().name(),
                    grant.startsAt(),
                    grant.endsAt(),
                    grant.reason(),
                    grant.grantedBy(),
                    grant.revokedAt());
        }
    }

    /** Apple 알림 한 건. {@code outcome}: APPLIED / DUPLICATE / UNOWNED / REJECTED. */
    public record NotificationResponse(
            String notificationId,
            String type,
            String subtype,
            String environment,
            String outcome,
            Instant receivedAt) {

        static NotificationResponse from(StoreNotificationRecord record) {
            return new NotificationResponse(
                    record.notificationId(),
                    record.type(),
                    record.subtype(),
                    record.environment().name(),
                    record.outcome(),
                    record.receivedAt());
        }
    }
}
