package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.AdminUserApiSpec;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AuthorizeAdminAccess;
import com.jaeychoi.omnime.domain.admin.activity.GetUserActivity;
import com.jaeychoi.omnime.domain.admin.activity.UserActivity;
import com.jaeychoi.omnime.domain.admin.directory.AdminUserCounts;
import com.jaeychoi.omnime.domain.admin.directory.AdminUserDetail;
import com.jaeychoi.omnime.domain.admin.directory.AdminUserIdentity;
import com.jaeychoi.omnime.domain.admin.directory.AdminUserIntegration;
import com.jaeychoi.omnime.domain.admin.directory.AdminUserStatus;
import com.jaeychoi.omnime.domain.admin.directory.AdminUserStatusFilter;
import com.jaeychoi.omnime.domain.admin.directory.AdminUserSummary;
import com.jaeychoi.omnime.domain.admin.directory.GetAdminUser;
import com.jaeychoi.omnime.domain.admin.directory.ListAdminUsers;
import com.jaeychoi.omnime.domain.admin.directory.ResetUserUsage;
import com.jaeychoi.omnime.domain.admin.report.AdminUserModeration;
import com.jaeychoi.omnime.domain.admin.report.UserModerationCounts;
import com.jaeychoi.omnime.domain.admin.suspension.AdminUserSuspension;
import com.jaeychoi.omnime.domain.admin.suspension.SuspendUser;
import com.jaeychoi.omnime.domain.admin.withdrawal.ListWithdrawalFeedback;
import com.jaeychoi.omnime.domain.admin.withdrawal.WithdrawalFeedbackSummary;
import com.jaeychoi.omnime.domain.interpretation.job.GetInterpretationUsage;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationUsage;
import com.jaeychoi.omnime.domain.user.account.UserNotFoundException;
import com.jaeychoi.omnime.support.common.CursorPage;
import com.jaeychoi.omnime.support.common.PageResult;

import lombok.RequiredArgsConstructor;

/**
 * 관리 콘솔의 회원 조회와, 회원을 고치는 유일한 경로인 사용량 초기화. 고치는 쪽은 유스케이스 안에서 감사
 * 기록을 함께 남긴다.
 *
 * <p>모든 엔드포인트가 등급을 <b>명시적으로</b> 요구한다. 읽기는 {@code VIEWER}, 초기화는 {@code OPERATOR}
 * 이상이다 — 요구하지 않는 것과 "읽기는 누구나"는 코드에서 구분되어야 등급을 늘리는 날 이 자리를
 * 빠뜨리지 않는다.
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

    private final ListAdminUsers listAdminUsers;
    private final GetAdminUser getAdminUser;
    private final ResetUserUsage resetUserUsage;
    private final GetInterpretationUsage getInterpretationUsage;
    private final GetUserActivity getUserActivity;
    private final SuspendUser suspendUser;
    private final UserModerationCounts moderationCounts;
    private final ListWithdrawalFeedback withdrawalFeedback;

    @Override
    @GetMapping
    public PageResult<AdminUserSummaryResponse> list(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "ALL") AdminUserStatusFilter status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(required = false) Integer size) {
        PageResult<AdminUserSummary> result = listAdminUsers.list(q, status, page, size);
        return new PageResult<>(
                result.content().stream().map(AdminUserSummaryResponse::from).toList(),
                result.page(),
                result.size(),
                result.totalElements());
    }

    /** 이 조회는 감사 로그를 남긴다. 남기는 자리는 유스케이스 안이다 — 컨트롤러를 하나 더 만들어도 함께 남는다. */
    @Override
    @GetMapping("/{id}")
    public AdminUserDetailResponse detail(
            @AuthenticationPrincipal Jwt admin, @PathVariable UUID id, HttpServletRequest request) {
        UUID adminId = adminId(admin);

        AdminUserDetail detail = getAdminUser.byId(adminId, id, ClientIp.of(request));
        return AdminUserDetailResponse.from(
                detail,
                usageOf(id),
                suspendUser.current(id).orElse(null),
                moderationCounts.of(id),
                withdrawalFeedback
                        .latestOf(id)
                        .map(AdminUserWithdrawalFeedbackResponse::from)
                        .orElse(null));
    }

    /**
     * 최근 활동. 요청·등록·거절·설정을 새것부터 한 줄로 섞는다. 사용자가 쓴 글은 싣지 않으므로 감사 로그를 남기지 않는다 — 개인정보를
     * 여는 것은 상세({@link #detail})다.
     */
    @Override
    @GetMapping("/{id}/activity")
    public CursorPage<UserActivity> activity(
            @PathVariable UUID id,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) Integer size) {
        return getUserActivity.of(id, cursor, size);
    }

    /**
     * 이번 달 AI 일정 변환 사용량을 초기화하고 초기화 뒤의 사용량을 돌려준다. 잡 기록은 지우지 않고 세는
     * 구간의 시작만 지금으로 당긴다. 감사 로그는 유스케이스 안에서 남는다.
     */
    @Override
    @RequiresAdminRole(AdminRole.OPERATOR)
    @PostMapping("/{id}/usage/reset")
    public AdminUserUsageResponse resetUsage(
            @AuthenticationPrincipal Jwt admin, @PathVariable UUID id, HttpServletRequest request) {
        UUID adminId = adminId(admin);

        resetUserUsage.reset(adminId, id, ClientIp.of(request));
        return AdminUserUsageResponse.from(getInterpretationUsage.of(id));
    }

    /**
     * 탈퇴 유예 중인 회원은 상세에는 보이지만 한도 구간을 셀 시간대를 읽을 수 없다. 숫자를 지어내지 않고
     * 비운다 — 0 / 30은 다 남았다는 뜻이라 모른다는 것과 정반대를 말한다.
     */
    private AdminUserUsageResponse usageOf(UUID userId) {
        try {
            return AdminUserUsageResponse.from(getInterpretationUsage.of(userId));
        } catch (UserNotFoundException withdrawn) {
            return null;
        }
    }

    /**
     * 정지를 건다(이미 걸려 있으면 새 값으로). 정지된 사람의 모든 요청은 403 {@code ACCOUNT_SUSPENDED}이고 푸시도 가지 않는다. 쓴 글은
     * 지우지 않는다. OPERATOR 이상, 감사 로그(SUSPEND_USER)는 유스케이스 안에서 남는다.
     */
    @Override
    @RequiresAdminRole(AdminRole.OPERATOR)
    @PutMapping("/{id}/suspension")
    public AdminUserSuspension suspend(
            @AuthenticationPrincipal Jwt admin,
            @PathVariable UUID id,
            @Valid @RequestBody SuspendRequest request,
            HttpServletRequest httpRequest) {
        UUID adminId = adminId(admin);
        return suspendUser.suspend(adminId, id, request.until(), request.reason(), ClientIp.of(httpRequest));
    }

    /** 정지를 푼다. 걸려 있지 않아도 204다. OPERATOR 이상, 실제로 풀었을 때만 감사 로그(UNSUSPEND_USER). */
    @Override
    @RequiresAdminRole(AdminRole.OPERATOR)
    @DeleteMapping("/{id}/suspension")
    public ResponseEntity<Void> unsuspend(
            @AuthenticationPrincipal Jwt admin, @PathVariable UUID id, HttpServletRequest httpRequest) {
        UUID adminId = adminId(admin);
        suspendUser.lift(adminId, id, ClientIp.of(httpRequest));
        return ResponseEntity.noContent().build();
    }

    /**
     * @param until 풀리는 때. 비우면 운영자가 풀 때까지. 지금보다 뒤여야 한다
     * @param reason 운영자가 적는 까닭(500자까지). 사용자에게 보이지 않는다
     */
    public record SuspendRequest(Instant until, @Size(max = 2000) String reason) {}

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
            long integrationCount,
            AdminUserStatus status,
            Instant withdrawnAt,
            boolean anonymized) {
        static AdminUserSummaryResponse from(AdminUserSummary summary) {
            return new AdminUserSummaryResponse(
                    summary.id(),
                    summary.nickname(),
                    summary.maskedEmail(),
                    summary.providers(),
                    summary.createdAt(),
                    summary.lastActiveAt(),
                    summary.scheduleCount(),
                    summary.integrationCount(),
                    summary.status(),
                    summary.withdrawnAt(),
                    summary.anonymized());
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
            AdminUserCounts counts,
            AdminUserUsageResponse usage,
            AdminUserSuspension suspension,
            AdminUserModeration moderation,
            AdminUserWithdrawalFeedbackResponse withdrawalFeedback) {
        static AdminUserDetailResponse from(
                AdminUserDetail detail,
                AdminUserUsageResponse usage,
                AdminUserSuspension suspension,
                AdminUserModeration moderation,
                AdminUserWithdrawalFeedbackResponse withdrawalFeedback) {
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
                    detail.counts(),
                    usage,
                    suspension,
                    moderation,
                    withdrawalFeedback);
        }
    }

    /**
     * 가장 최근 탈퇴 사유. 사유 없이 탈퇴했거나 탈퇴한 적이 없으면 상세의 이 칸이 비어 있다. <b>"기타"의 글은 싣지 않는다</b> — 있는지만
     * 말하고, 글은 {@code GET /admin/v1/withdrawal-feedback/{id}}가 감사 로그와 함께 준다.
     */
    public record AdminUserWithdrawalFeedbackResponse(
            UUID id, String reason, boolean hasDetail, Instant withdrawnAt, Instant restoredAt) {
        static AdminUserWithdrawalFeedbackResponse from(WithdrawalFeedbackSummary feedback) {
            return new AdminUserWithdrawalFeedbackResponse(
                    feedback.id(),
                    feedback.reason(),
                    feedback.hasDetail(),
                    feedback.withdrawnAt(),
                    feedback.restoredAt());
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

    /**
     * 이번 구간의 AI 일정 변환 사용량. 앱의 사용량 화면과 상한 판정이 보는 것과 같은 셈이다.
     *
     * <p>{@code periodStartsAt}은 지금 세기 시작한 시각(달의 첫날 또는 그 뒤의 초기화), {@code lastResetAt}은
     * 이번 구간 안에서 관리자가 초기화한 시각이다. <b>이름에 {@code Admin}을 붙인다</b> — springdoc은 중첩
     * record를 단순 이름으로 스키마에 올려, 앱의 {@code UsageResponse}와 부딪힌다.
     */
    public record AdminUserUsageResponse(
            long used, int limit, Instant periodStartsAt, Instant resetsAt, Instant lastResetAt) {
        static AdminUserUsageResponse from(InterpretationUsage usage) {
            return new AdminUserUsageResponse(
                    usage.used(), usage.limit(), usage.periodStartsAt(), usage.resetsAt(), usage.lastResetAt());
        }
    }
}
