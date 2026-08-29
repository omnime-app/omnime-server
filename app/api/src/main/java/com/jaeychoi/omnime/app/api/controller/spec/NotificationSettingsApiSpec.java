package com.jaeychoi.omnime.app.api.controller.spec;

import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.NotificationSettingsController.NotificationSettingsPatchRequest;
import com.jaeychoi.omnime.app.api.controller.NotificationSettingsController.NotificationSettingsResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "NotificationSettings", description = "알림 수신 설정 조회·변경")
public interface NotificationSettingsApiSpec {

    @Operation(summary = "알림 설정 조회", description = "일정 알림·AI 제안·마케팅 수신 여부를 조회한다. 설정이 없으면 기본값으로 만들어 돌려준다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    NotificationSettingsResponse get(Jwt accessToken);

    @Operation(summary = "알림 설정 변경", description = "준 필드만 바꾼다. null인 필드는 값을 유지한다.")
    @ApiResponse(responseCode = "200", description = "변경 성공")
    NotificationSettingsResponse update(Jwt accessToken, NotificationSettingsPatchRequest request);
}
