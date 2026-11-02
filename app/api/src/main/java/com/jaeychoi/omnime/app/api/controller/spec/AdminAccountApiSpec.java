package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.AdminAccountController.AdminAccountResponse;
import com.jaeychoi.omnime.app.api.controller.AdminAccountController.CreateRequest;
import com.jaeychoi.omnime.app.api.controller.AdminAccountController.RoleRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Admin", description = "관리 콘솔 전용. 사용자 앱은 호출하지 않는다")
public interface AdminAccountApiSpec {

    @Operation(
            summary = "관리자 계정 목록",
            description =
                    """
                    관리자 계정 전부(정지 포함, 이메일 차례). 비밀번호 해시는 싣지 않는다. lastSignedInAt은 한 번도 로그인하지 않았으면 null.
                    OWNER만.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "403", description = "OWNER가 아니다")
    List<AdminAccountResponse> list();

    @Operation(
            summary = "관리자 계정 만들기",
            description =
                    """
                    이메일·초기 비밀번호·역할(VIEWER|OPERATOR|OWNER)로 계정을 만든다. 상태는 ACTIVE. 비밀번호는 12자 이상 72바이트 이하이고
                    bcrypt 해시로만 저장된다 — 응답·로그·감사 기록에 실리지 않으니 만든 사람이 따로 전한다. 이메일은 소문자로 접고, 대소문자만
                    다른 같은 이메일이 있으면 409 ADMIN_EMAIL_TAKEN. OWNER만, 감사 로그 MANAGE_ADMIN(detail: create role=…).
                    """)
    @ApiResponse(responseCode = "201", description = "만듦 — 그 계정의 줄")
    @ApiResponse(responseCode = "400", description = "본문 모양이 틀렸다, 비밀번호가 12자보다 짧거나 72바이트보다 길다(ADMIN_PASSWORD_INVALID)")
    @ApiResponse(responseCode = "403", description = "OWNER가 아니다")
    @ApiResponse(responseCode = "409", description = "같은 이메일의 계정이 있다(ADMIN_EMAIL_TAKEN)")
    ResponseEntity<AdminAccountResponse> create(Jwt admin, CreateRequest request, HttpServletRequest httpRequest);

    @Operation(
            summary = "관리자 역할 바꾸기",
            description =
                    """
                    다른 관리자의 역할을 바꾼다. 그 사람의 다음 요청부터 먹는다(이미 받은 세션 그대로). 같은 역할이면 아무것도 하지 않는다.
                    자기 자신은 바꿀 수 없다(400 ADMIN_SELF_CHANGE). 정지되지 않은 OWNER가 하나도 남지 않게 되면 409 ADMIN_LAST_OWNER.
                    두 OWNER가 동시에 서로를 강등하면 먼저 처리된 쪽만 되고 다른 쪽은 403이다(이미 OWNER가 아니므로). OWNER만, 감사 로그
                    MANAGE_ADMIN(detail: role=이전->이후).
                    """)
    @ApiResponse(responseCode = "200", description = "바꿈 — 그 계정의 줄")
    @ApiResponse(responseCode = "400", description = "자기 자신이다(ADMIN_SELF_CHANGE), 역할 값이 틀렸다")
    @ApiResponse(responseCode = "403", description = "OWNER가 아니다(처리 직전에 강등된 경우 포함)")
    @ApiResponse(responseCode = "404", description = "그런 관리자가 없다(ADMIN_NOT_FOUND)")
    @ApiResponse(responseCode = "409", description = "마지막 활성 OWNER다(ADMIN_LAST_OWNER)")
    AdminAccountResponse changeRole(Jwt admin, UUID adminId, RoleRequest request, HttpServletRequest httpRequest);

    @Operation(
            summary = "관리자 정지",
            description =
                    """
                    다른 관리자를 정지한다. 그 사람이 이미 받은 세션도 다음 요청부터 모든 관리 API에서 403이고 로그인도 막힌다. 운영 채널 버튼도
                    먹지 않는다. 이미 정지돼 있으면 그대로. 자기 자신은 400 ADMIN_SELF_CHANGE, 마지막 활성 OWNER면 409 ADMIN_LAST_OWNER.
                    OWNER만, 감사 로그 MANAGE_ADMIN(detail: status=ACTIVE->SUSPENDED).
                    """)
    @ApiResponse(responseCode = "200", description = "정지함 — 그 계정의 줄")
    @ApiResponse(responseCode = "400", description = "자기 자신이다(ADMIN_SELF_CHANGE)")
    @ApiResponse(responseCode = "403", description = "OWNER가 아니다")
    @ApiResponse(responseCode = "404", description = "그런 관리자가 없다(ADMIN_NOT_FOUND)")
    @ApiResponse(responseCode = "409", description = "마지막 활성 OWNER다(ADMIN_LAST_OWNER)")
    AdminAccountResponse suspend(Jwt admin, UUID adminId, HttpServletRequest httpRequest);

    @Operation(
            summary = "관리자 정지 풀기",
            description =
                    """
                    정지를 푼다. 역할은 정지 전 그대로다. 이미 활성이면 그대로. OWNER만, 감사 로그 MANAGE_ADMIN(detail: status=SUSPENDED->ACTIVE).
                    """)
    @ApiResponse(responseCode = "200", description = "풀었음 — 그 계정의 줄")
    @ApiResponse(responseCode = "400", description = "자기 자신이다(ADMIN_SELF_CHANGE)")
    @ApiResponse(responseCode = "403", description = "OWNER가 아니다")
    @ApiResponse(responseCode = "404", description = "그런 관리자가 없다(ADMIN_NOT_FOUND)")
    AdminAccountResponse unsuspend(Jwt admin, UUID adminId, HttpServletRequest httpRequest);
}
