package com.jaeychoi.omnime.domain.admin;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.UuidV7;

/** 관리자가 한 일 한 줄. 대상이 없는 행동({@link AdminAuditAction#SIGN_IN})은 target이 비어 있다. */
public record AdminAuditLog(
        UUID id,
        UUID adminId,
        AdminAuditAction action,
        String targetType,
        UUID targetId,
        String ip,
        Instant createdAt) {

    public static AdminAuditLog of(
            UUID adminId, AdminAuditAction action, String targetType, UUID targetId, String ip, Instant now) {
        return new AdminAuditLog(UuidV7.generate(), adminId, action, targetType, targetId, ip, now);
    }
}
