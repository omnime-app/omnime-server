package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.AdminOpsOperatorController.LinkRequest;
import com.jaeychoi.omnime.domain.admin.ops.OpsOperatorLink;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Admin", description = "관리 콘솔 전용. 사용자 앱은 호출하지 않는다")
public interface AdminOpsOperatorApiSpec {

    @Operation(
            summary = "운영 채널 짝 목록",
            description =
                    """
                    활성 OPERATOR·OWNER 관리자 전부(이메일 차례)와 운영 채널(Discord) 사용자 id. 짝이 없으면 channelUserRef·linkedAt이
                    null이다. 버튼 권한은 짝 + 그때의 등급·상태로 판단하므로 VIEWER·정지된 관리자는 실리지 않는다. OPERATOR 이상.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "403", description = "VIEWER는 볼 수 없다")
    List<OpsOperatorLink> list(Jwt admin);

    @Operation(
            summary = "운영 채널 짝 맺기",
            description =
                    """
                    관리자 adminId에게 운영 채널 사용자 id(channelUserRef, 17~20자리 숫자)를 짝짓는다. 관리자 하나에 짝 하나라 이미 있으면 바꾼다.
                    같은 id로 다시 맺으면 그대로다(linkedAt도). 그 id가 이미 다른 관리자의 짝이면 409 OPS_CHANNEL_USER_TAKEN — 먼저 그
                    관리자의 짝을 푼다. 응답은 맺은 뒤의 그 관리자 줄. OPERATOR 이상, 감사 로그 LINK_OPS_OPERATOR(detail에 id).
                    """)
    @ApiResponse(responseCode = "200", description = "맺음 — 그 관리자의 줄")
    @ApiResponse(
            responseCode = "400",
            description =
                    "id가 17~20자리 숫자가 아니다(OPS_CHANNEL_USER_INVALID), 활성 OPERATOR·OWNER가 아니다(OPS_ADMIN_NOT_ELIGIBLE)")
    @ApiResponse(responseCode = "403", description = "VIEWER는 맺을 수 없다")
    @ApiResponse(responseCode = "404", description = "그런 관리자가 없다(ADMIN_NOT_FOUND)")
    @ApiResponse(responseCode = "409", description = "이미 다른 관리자의 짝이다(OPS_CHANNEL_USER_TAKEN)")
    OpsOperatorLink link(Jwt admin, UUID adminId, LinkRequest request, HttpServletRequest httpRequest);

    @Operation(
            summary = "운영 채널 짝 풀기",
            description =
                    """
                    관리자 adminId의 짝을 푼다. 그 뒤 그 운영 채널 사용자의 버튼은 아무것도 하지 않는다. 등급·상태를 보지 않으므로 정지·강등된
                    관리자의 짝도 풀린다. 짝이 없으면 404 OPS_OPERATOR_NOT_LINKED. OPERATOR 이상, 감사 로그 UNLINK_OPS_OPERATOR.
                    """)
    @ApiResponse(responseCode = "204", description = "풀었음")
    @ApiResponse(responseCode = "403", description = "VIEWER는 풀 수 없다")
    @ApiResponse(responseCode = "404", description = "짝이 없다(OPS_OPERATOR_NOT_LINKED)")
    ResponseEntity<Void> unlink(Jwt admin, UUID adminId, HttpServletRequest httpRequest);
}
