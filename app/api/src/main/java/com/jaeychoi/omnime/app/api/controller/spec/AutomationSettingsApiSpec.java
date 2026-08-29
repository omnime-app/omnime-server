package com.jaeychoi.omnime.app.api.controller.spec;

import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.AutomationSettingsController.AutomationSettingsPatchRequest;
import com.jaeychoi.omnime.app.api.controller.AutomationSettingsController.AutomationSettingsResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "AutomationSettings", description = "AI 자동 처리 모드 설정 조회·변경")
public interface AutomationSettingsApiSpec {

    @Operation(summary = "자동화 설정 조회", description = "입력 소스별 자동 처리 모드와 최소 신뢰도를 조회한다. 설정이 없으면 기본값으로 만들어 돌려준다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    AutomationSettingsResponse get(Jwt accessToken);

    @Operation(summary = "자동화 설정 변경", description = "준 필드만 바꾼다. sourceOverrides는 준 키만 갱신하고 값이 null이면 그 소스의 재정의를 제거한다.")
    @ApiResponse(responseCode = "200", description = "변경 성공")
    AutomationSettingsResponse update(Jwt accessToken, AutomationSettingsPatchRequest request);
}
