package com.jaeychoi.omnime.app.api.controller.spec;

import java.time.Instant;
import java.util.UUID;

import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.domain.admin.audit.AdminAuditEntry;
import com.jaeychoi.omnime.support.common.PageResult;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Admin", description = "관리 콘솔 전용. 사용자 앱은 호출하지 않는다")
public interface AdminAuditLogApiSpec {

    @Operation(
            summary = "운영 기록",
            description =
                    """
                    최근 차례. 조건은 모두 선택 — adminId, action(AdminAuditAction 이름: VIEW_REPORT_ORIGINAL·RESOLVE_REPORT·HIDE_TEAM·
                    UNHIDE_TEAM·SUSPEND_USER·UNSUSPEND_USER·VIEW_TEAM_ORIGINAL·ADD_BANNED_WORDS·REMOVE_BANNED_WORD 등), targetType·targetId,
                    기간 from 이상 to 미만. page 0부터, size 기본 20·최대 50. OWNER만. 이 조회는 기록하지 않는다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "모르는 action이거나 기간이 거꾸로")
    @ApiResponse(responseCode = "403", description = "OWNER가 아니다")
    PageResult<AdminAuditEntry> list(
            Jwt admin,
            UUID adminId,
            String action,
            String targetType,
            UUID targetId,
            Instant from,
            Instant to,
            int page,
            Integer size);
}
