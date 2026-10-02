package com.jaeychoi.omnime.domain.admin;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 관리자가 한 일 한 줄. 대상이 없는 행동({@link AdminAuditAction#SIGN_IN})은 target이 비어 있다.
 *
 * <p>{@code detail}은 대상 id만으로는 답할 수 없는 그 순간의 사실이다 — 광고성 푸시를 시험으로 보냈는지, 몇 명에게
 * 보냈는지. 대부분의 행동은 비어 있다. 사용자가 쓴 글이나 개인정보는 넣지 않는다.
 */
public record AdminAuditLog(
        UUID id,
        UUID adminId,
        AdminAuditAction action,
        String targetType,
        UUID targetId,
        String ip,
        Instant createdAt,
        String detail) {

    public static AdminAuditLog of(
            UUID adminId, AdminAuditAction action, String targetType, UUID targetId, String ip, Instant now) {
        return of(adminId, action, targetType, targetId, ip, now, null);
    }

    public static AdminAuditLog of(
            UUID adminId,
            AdminAuditAction action,
            String targetType,
            UUID targetId,
            String ip,
            Instant now,
            String detail) {
        return new AdminAuditLog(UuidV7.generate(), adminId, action, targetType, targetId, ip, now, detail);
    }
}
