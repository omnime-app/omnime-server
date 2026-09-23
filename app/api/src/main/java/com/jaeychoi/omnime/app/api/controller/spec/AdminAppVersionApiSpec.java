package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.AdminAppVersionController.AdminAppVersionResponse;
import com.jaeychoi.omnime.app.api.controller.AdminAppVersionController.AppVersionPolicyBody;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Admin AppVersion", description = "관리 콘솔의 앱 버전 정책")
public interface AdminAppVersionApiSpec {

    @Operation(summary = "버전 정책 전체", description = "플랫폼마다 최소·최신 버전과 마지막으로 바꾼 때. VIEWER 이상.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "403", description = "관리자 권한 없음")
    List<AdminAppVersionResponse> list(@Parameter(hidden = true) Jwt admin);

    @Operation(
            summary = "버전 정책 고치기",
            description = "OPERATOR 이상. 곧바로 적용된다 — 앱은 켤 때와 앞으로 돌아올 때 묻는다. 최소를 올리면 그보다 낮은 앱이 "
                    + "업데이트하기 전까지 막히므로 새 버전이 스토어에 나간 뒤에 올린다. EDIT_APP_VERSION_POLICY가 감사 로그에 남는다.")
    @ApiResponse(responseCode = "200", description = "고침")
    @ApiResponse(responseCode = "400", description = "버전이 1.6.1 꼴이 아니거나 최소가 최신보다 높음(code INVALID_APP_VERSION_POLICY)")
    @ApiResponse(responseCode = "403", description = "OPERATOR 미만")
    @ApiResponse(responseCode = "404", description = "정책이 없는 플랫폼")
    AdminAppVersionResponse edit(
            @Parameter(hidden = true) Jwt admin,
            @Parameter(description = "ios") String platform,
            AppVersionPolicyBody request,
            @Parameter(hidden = true) HttpServletRequest httpRequest);
}
