package com.jaeychoi.omnime.domain.admin.directory;

import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;

import lombok.RequiredArgsConstructor;

/**
 * 회원 한 명의 상세. <b>여는 순간을 감사 로그에 남긴다</b> — 남의 개인정보를 연 것이라 누가 언제
 * 누구를 열었는지가 남아야 한다.
 *
 * <p><b>찾은 뒤에 남긴다.</b> 먼저 남기면 없는 id를 훑는 것만으로 기록이 쌓여, 실제 열람과 헛짚음이
 * 같은 무게로 섞인다.
 */
@RequiredArgsConstructor
public class GetAdminUser {

    private final AdminUserDirectoryRepository users;
    private final RecordAdminAction audit;

    public AdminUserDetail byId(UUID adminId, UUID userId, String ip) {
        AdminUserDetail detail = users.findDetail(userId).orElseThrow(() -> new AdminUserNotFoundException(userId));
        audit.record(adminId, AdminAuditAction.VIEW_USER, TARGET_TYPE, userId, ip);
        return detail;
    }

    /**
     * 회원이 있는지만 본다(탈퇴한 회원 포함 — 관리 화면은 그들도 본다). 조회 기록을 남기지 않는다 — 결제·권한
     * 화면이 이것을 먼저 부르는데, 그때마다 "회원 조회"가 감사 기록에 쌓이면 기록이 부풀어 읽히지 않는다.
     */
    public void requireExists(UUID userId) {
        if (users.findDetail(userId).isEmpty()) {
            throw new AdminUserNotFoundException(userId);
        }
    }

    static final String TARGET_TYPE = "user";
}
