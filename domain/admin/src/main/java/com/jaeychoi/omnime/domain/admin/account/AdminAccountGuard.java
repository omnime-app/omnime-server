package com.jaeychoi.omnime.domain.admin.account;

import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.AdminAccessDeniedException;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AdminStatus;

import lombok.RequiredArgsConstructor;

/**
 * 계정 바꾸기 셋(만들기·역할·정지)이 같이 쓰는 검사. 전부 {@link AdminAccounts#lock()} <b>뒤에</b> 부른다.
 *
 * <p><b>하는 사람을 잠근 뒤 다시 본다.</b> 등급 검사(인터셉터)는 잠금 전에 지나갔다. OWNER 둘이 같은 순간에 서로를 강등하면, 먼저 잠근 쪽이
 * 상대를 OPERATOR로 내린 뒤에 상대가 잠금을 얻는다 — 그때 상대는 이미 OWNER가 아니므로 여기서 403이다. 그래서 OWNER가 0이 되지 않는다.
 */
@RequiredArgsConstructor
final class AdminAccountGuard {

    static final String TARGET_TYPE = "admin";

    private final AdminAccounts accounts;

    /** 하는 사람이 <b>지금도</b> 정지되지 않은 OWNER인가. 아니면 403. */
    void requireActiveOwner(UUID actorId) {
        AdminAccount actor =
                accounts.find(actorId).orElseThrow(() -> new AdminAccessDeniedException("account is gone"));
        if (!actor.isActiveOwner()) {
            throw new AdminAccessDeniedException("only an active OWNER can manage admins");
        }
    }

    /** 바꿀 계정. 자기 자신이면 400 — 자기를 정지·강등하면 그 순간 이 화면에서 쫓겨나고, OWNER가 혼자였다면 아무도 못 되돌린다. */
    AdminAccount target(UUID actorId, UUID targetId) {
        if (actorId.equals(targetId)) {
            throw new AdminAccountRefusedException(
                    AdminAccountRefusedException.Reason.SELF, "an admin cannot change their own role or status");
        }
        return accounts.find(targetId).orElseThrow(() -> new AdminAccountNotFoundException(targetId));
    }

    /**
     * 이 변경 뒤에도 정지되지 않은 OWNER가 남는가. 하는 사람이 활성 OWNER이고 자기 자신은 바꾸지 못하므로 정상 흐름에서는 늘 남는다 — 그
     * 두 검사 중 하나가 언젠가 풀려도 OWNER가 0이 되지 않게 하는 마지막 칸이다.
     */
    void keepAnOwner(AdminAccount before, AdminRole role, AdminStatus status) {
        boolean staysOwner = role == AdminRole.OWNER && status == AdminStatus.ACTIVE;
        if (before.isActiveOwner() && !staysOwner && accounts.countActiveOwners() <= 1) {
            throw new AdminAccountRefusedException(
                    AdminAccountRefusedException.Reason.LAST_OWNER, "the last active OWNER cannot be removed");
        }
    }
}
