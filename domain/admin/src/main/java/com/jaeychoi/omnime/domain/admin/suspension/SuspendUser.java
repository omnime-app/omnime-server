package com.jaeychoi.omnime.domain.admin.suspension;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;
import com.jaeychoi.omnime.domain.admin.directory.AdminUserNotFoundException;

import lombok.RequiredArgsConstructor;

/**
 * 사용자를 정지하고 푼다(OPERATOR 이상). 정지된 사람의 요청은 모두 403 {@code ACCOUNT_SUSPENDED}이고 푸시도 가지 않는다. 쓴 글·일정은
 * 지우지 않는다. 건 뒤·푼 뒤에 감사 로그를 남긴다 — 헛짚은 요청은 남기지 않는다.
 */
@RequiredArgsConstructor
public class SuspendUser {

    static final String TARGET_TYPE = "user";
    static final int MAX_REASON = 500;

    private final AdminUserSuspensions suspensions;
    private final RecordAdminAction audit;
    private final Clock clock;

    /**
     * @param until 풀리는 때. 비우면 풀 때까지
     * @throws InvalidSuspensionException 까닭이 비었거나 500자를 넘거나, 풀리는 때가 지금보다 앞이다(400)
     * @throws AdminUserNotFoundException 없거나 탈퇴한 사람이다(404)
     */
    public AdminUserSuspension suspend(UUID adminId, UUID userId, Instant until, String reason, String ip) {
        Instant now = clock.instant();
        if (reason == null || reason.isBlank()) {
            throw new InvalidSuspensionException("reason must not be blank");
        }
        if (reason.strip().length() > MAX_REASON) {
            throw new InvalidSuspensionException("reason must not exceed " + MAX_REASON + " characters");
        }
        if (until != null && !until.isAfter(now)) {
            throw new InvalidSuspensionException("until must be in the future");
        }
        if (!suspensions.suspend(userId, now, until, reason.strip())) {
            throw new AdminUserNotFoundException(userId);
        }
        audit.record(
                adminId,
                AdminAuditAction.SUSPEND_USER,
                TARGET_TYPE,
                userId,
                ip,
                until == null ? "until=indefinite" : "until=" + until);
        return suspensions.of(userId).orElseThrow(() -> new AdminUserNotFoundException(userId));
    }

    /** 회원 상세에 싣는 지금의 정지. 걸려 있지 않으면 비어 있다. 읽기라 감사 로그를 남기지 않는다(상세가 남긴다). */
    public Optional<AdminUserSuspension> current(UUID userId) {
        return suspensions.of(userId);
    }

    /** 이미 풀려 있으면 그대로 성공이다(두 운영자가 같이 눌러도) — 실제로 푼 때만 감사 로그를 남긴다. */
    public void lift(UUID adminId, UUID userId, String ip) {
        if (suspensions.lift(userId)) {
            audit.record(adminId, AdminAuditAction.UNSUSPEND_USER, TARGET_TYPE, userId, ip);
        }
    }
}
