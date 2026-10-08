package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.AdminAuditLogApiSpec;
import com.jaeychoi.omnime.domain.admin.AdminPageRequest;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AuthorizeAdminAccess;
import com.jaeychoi.omnime.domain.admin.audit.AdminAuditEntry;
import com.jaeychoi.omnime.domain.admin.audit.ListAdminAuditLogs;
import com.jaeychoi.omnime.support.common.PageResult;

import lombok.RequiredArgsConstructor;

/** 운영 기록 — {@code OWNER}만. 운영자가 누구의 무엇을 열고 바꿨는지를 본다. */
@RequiredArgsConstructor
@RestController
@RequestMapping("/admin/v1/audit-logs")
public class AdminAuditLogController implements AdminAuditLogApiSpec {

    private final AuthorizeAdminAccess authorize;
    private final ListAdminAuditLogs listAdminAuditLogs;

    @Override
    @GetMapping
    public PageResult<AdminAuditEntry> list(
            @AuthenticationPrincipal Jwt admin,
            @RequestParam(required = false) UUID adminId,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String targetType,
            @RequestParam(required = false) UUID targetId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(required = false) Integer size) {
        authorize.require(UUID.fromString(admin.getSubject()), AdminRole.OWNER);
        return listAdminAuditLogs.list(
                adminId, action, targetType, targetId, from, to, new AdminPageRequest(page, size));
    }
}
