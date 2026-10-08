package com.jaeychoi.omnime.domain.admin.audit;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.PageRequest;
import com.jaeychoi.omnime.support.common.PageResult;

/** 운영 기록 읽기. 쓰기는 {@code AdminAuditLogRepository} 하나뿐이다. */
public interface AdminAuditLogQueries {

    /**
     * 최근 차례. 조건은 모두 선택이다.
     *
     * @param action {@code AdminAuditAction}의 이름
     */
    PageResult<AdminAuditEntry> find(
            UUID adminId, String action, String targetType, UUID targetId, Instant from, Instant to, PageRequest page);
}
