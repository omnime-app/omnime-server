package com.jaeychoi.omnime.domain.admin;

import java.time.Clock;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 감사 로그를 남기는 유일한 자리. 호출부가 {@link AdminAuditLog}를 직접 만들지 않게 하면,
 * 시각을 어디서 얻는지가 한 곳으로 모인다.
 */
@RequiredArgsConstructor
public class RecordAdminAction {

    private final AdminAuditLogRepository logs;
    private final Clock clock;

    public void record(UUID adminId, AdminAuditAction action, String ip) {
        record(adminId, action, null, null, ip);
    }

    public void record(UUID adminId, AdminAuditAction action, String targetType, UUID targetId, String ip) {
        logs.append(AdminAuditLog.of(adminId, action, targetType, targetId, ip, clock.instant()));
    }

    /** 대상 id만으로는 답할 수 없는 사실을 함께 남긴다. 무엇을 넣을지는 {@link AdminAuditLog}에 적어 두었다. */
    public void record(
            UUID adminId, AdminAuditAction action, String targetType, UUID targetId, String ip, String detail) {
        logs.append(AdminAuditLog.of(adminId, action, targetType, targetId, ip, clock.instant(), detail));
    }
}
