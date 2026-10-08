package com.jaeychoi.omnime.domain.admin.audit;

import java.time.Instant;
import java.util.Arrays;
import java.util.Locale;
import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.AdminPageRequest;
import com.jaeychoi.omnime.support.common.PageRequest;
import com.jaeychoi.omnime.support.common.PageResult;

import lombok.RequiredArgsConstructor;

/**
 * 운영 기록(OWNER만) — 누가 언제 누구의 무엇을 열고 바꿨는지. 기록을 읽는 것은 기록하지 않는다(읽을 때마다 쌓이면 정작 남겨야 할 행동이
 * 묻힌다).
 */
@RequiredArgsConstructor
public class ListAdminAuditLogs {

    private final AdminAuditLogQueries logs;

    /** @throws PageRequest.InvalidPageRequestException 모르는 행동이거나 기간이 거꾸로다(400) */
    public PageResult<AdminAuditEntry> list(
            UUID adminId,
            String action,
            String targetType,
            UUID targetId,
            Instant from,
            Instant to,
            AdminPageRequest page) {
        String normalized =
                action == null || action.isBlank() ? null : action.strip().toUpperCase(Locale.ROOT);
        if (normalized != null
                && Arrays.stream(AdminAuditAction.values())
                        .noneMatch(known -> known.name().equals(normalized))) {
            throw new PageRequest.InvalidPageRequestException("unknown audit action: " + normalized);
        }
        if (from != null && to != null && !from.isBefore(to)) {
            throw new PageRequest.InvalidPageRequestException("from must be before to");
        }
        String type = targetType == null || targetType.isBlank() ? null : targetType.strip();
        return logs.find(adminId, normalized, type, targetId, from, to, page.toPageRequest());
    }
}
