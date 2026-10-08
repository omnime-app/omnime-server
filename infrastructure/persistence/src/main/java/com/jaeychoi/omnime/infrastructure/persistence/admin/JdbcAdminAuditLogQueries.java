package com.jaeychoi.omnime.infrastructure.persistence.admin;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.audit.AdminAuditEntry;
import com.jaeychoi.omnime.domain.admin.audit.AdminAuditLogQueries;
import com.jaeychoi.omnime.support.common.PageRequest;
import com.jaeychoi.omnime.support.common.PageResult;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/** 운영 기록 읽기 — 조건은 모두 선택이고 최근 차례다. 운영자 이메일을 붙인다(계정이 지워졌으면 비어 있다). */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcAdminAuditLogQueries implements AdminAuditLogQueries {

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public PageResult<AdminAuditEntry> find(
            UUID adminId, String action, String targetType, UUID targetId, Instant from, Instant to, PageRequest page) {
        String where = " WHERE TRUE"
                + (adminId == null ? "" : " AND l.admin_id = :adminId")
                + (action == null ? "" : " AND l.action = :action")
                + (targetType == null ? "" : " AND l.target_type = :targetType")
                + (targetId == null ? "" : " AND l.target_id = :targetId")
                + (from == null ? "" : " AND l.created_at >= :from")
                + (to == null ? "" : " AND l.created_at < :to");
        MapSqlParameterSource params = new MapSqlParameterSource("adminId", adminId)
                .addValue("action", action)
                .addValue("targetType", targetType)
                .addValue("targetId", targetId)
                .addValue("from", from == null ? null : from.atOffset(ZoneOffset.UTC))
                .addValue("to", to == null ? null : to.atOffset(ZoneOffset.UTC))
                .addValue("limit", page.size())
                .addValue("offset", (long) page.page() * page.size());
        Long total = jdbc.queryForObject("SELECT count(*) FROM admin_audit_logs l" + where, params, Long.class);
        List<AdminAuditEntry> rows = jdbc.query(
                "SELECT l.*, a.email FROM admin_audit_logs l LEFT JOIN admins a ON a.id = l.admin_id" + where
                        + " ORDER BY l.created_at DESC, l.id DESC LIMIT :limit OFFSET :offset",
                params,
                (rs, i) -> new AdminAuditEntry(
                        rs.getObject("id", UUID.class),
                        rs.getObject("admin_id", UUID.class),
                        rs.getString("email"),
                        rs.getString("action"),
                        rs.getString("target_type"),
                        rs.getObject("target_id", UUID.class),
                        rs.getString("ip"),
                        rs.getString("detail"),
                        rs.getObject("created_at", OffsetDateTime.class).toInstant()));
        return new PageResult<>(rows, page.page(), page.size(), total == null ? 0 : total);
    }
}
