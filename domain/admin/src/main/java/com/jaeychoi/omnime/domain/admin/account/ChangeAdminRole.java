package com.jaeychoi.omnime.domain.admin.account;

import java.time.Clock;
import java.util.Objects;
import java.util.UUID;

import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;

import lombok.RequiredArgsConstructor;

/**
 * 다른 관리자의 역할을 바꾼다(OWNER만). 바뀐 역할은 그 사람의 <b>다음 요청부터</b> 먹는다 — 등급 검사가 토큰의 역할이 아니라 요청마다 계정을
 * 다시 읽기 때문이다. 같은 역할로 바꾸면 아무것도 하지 않고 기록도 남기지 않는다.
 */
@RequiredArgsConstructor
public class ChangeAdminRole {

    private final AdminAccounts accounts;
    private final RecordAdminAction audit;
    private final Clock clock;

    /**
     * @throws AdminAccountRefusedException 자기 자신(400 {@code ADMIN_SELF_CHANGE}), 마지막 OWNER(409 {@code ADMIN_LAST_OWNER})
     * @throws AdminAccountNotFoundException 그런 계정이 없다(404)
     * @throws com.jaeychoi.omnime.domain.admin.AdminAccessDeniedException 하는 사람이 지금은 활성 OWNER가 아니다(403)
     */
    @Transactional
    public AdminAccount change(UUID actorId, UUID targetId, AdminRole role, String ip) {
        Objects.requireNonNull(role, "role");
        accounts.lock();
        AdminAccountGuard guard = new AdminAccountGuard(accounts);
        guard.requireActiveOwner(actorId);
        AdminAccount before = guard.target(actorId, targetId);
        if (before.role() == role) {
            return before;
        }
        guard.keepAnOwner(before, role, before.status());

        accounts.changeRole(targetId, role, clock.instant());
        audit.record(
                actorId,
                AdminAuditAction.MANAGE_ADMIN,
                AdminAccountGuard.TARGET_TYPE,
                targetId,
                ip,
                "role=" + before.role() + "->" + role);
        return accounts.find(targetId).orElseThrow(() -> new AdminAccountNotFoundException(targetId));
    }
}
