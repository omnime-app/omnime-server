package com.jaeychoi.omnime.domain.admin.account;

import java.time.Clock;
import java.util.Objects;
import java.util.UUID;

import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.AdminStatus;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;

import lombok.RequiredArgsConstructor;

/**
 * 다른 관리자를 정지하거나 정지를 푼다(OWNER만). 계정을 지우지 않는다 — 지우면 그가 남긴 감사 로그가 주인을 잃는다.
 *
 * <p><b>정지는 이미 받은 세션까지 막는다.</b> 관리 API·세션 확인·운영 채널 버튼이 전부 토큰이 아니라 그때의 계정 상태를 다시 읽으므로, 정지된
 * 다음 요청부터 403이다. 지울 서버 세션은 따로 없다(리프레시 토큰을 두지 않는다). 같은 상태로 바꾸면 아무것도 하지 않는다.
 */
@RequiredArgsConstructor
public class ChangeAdminStatus {

    private final AdminAccounts accounts;
    private final RecordAdminAction audit;
    private final Clock clock;

    /**
     * @throws AdminAccountRefusedException 자기 자신(400 {@code ADMIN_SELF_CHANGE}), 마지막 OWNER(409 {@code ADMIN_LAST_OWNER})
     * @throws AdminAccountNotFoundException 그런 계정이 없다(404)
     * @throws com.jaeychoi.omnime.domain.admin.AdminAccessDeniedException 하는 사람이 지금은 활성 OWNER가 아니다(403)
     */
    @Transactional
    public AdminAccount change(UUID actorId, UUID targetId, AdminStatus status, String ip) {
        Objects.requireNonNull(status, "status");
        accounts.lock();
        AdminAccountGuard guard = new AdminAccountGuard(accounts);
        guard.requireActiveOwner(actorId);
        AdminAccount before = guard.target(actorId, targetId);
        if (before.status() == status) {
            return before;
        }
        guard.keepAnOwner(before, before.role(), status);

        accounts.changeStatus(targetId, status, clock.instant());
        audit.record(
                actorId,
                AdminAuditAction.MANAGE_ADMIN,
                AdminAccountGuard.TARGET_TYPE,
                targetId,
                ip,
                "status=" + before.status() + "->" + status);
        return accounts.find(targetId).orElseThrow(() -> new AdminAccountNotFoundException(targetId));
    }
}
