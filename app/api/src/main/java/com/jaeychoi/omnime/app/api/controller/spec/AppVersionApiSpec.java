package com.jaeychoi.omnime.app.api.controller.spec;

import org.springframework.http.ResponseEntity;

import com.jaeychoi.omnime.app.api.controller.AppVersionController.AppVersionResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "AppVersion", description = "앱이 켜질 때 묻는 버전 정책")
@SecurityRequirements // 인증 없이 호출한다
public interface AppVersionApiSpec {

    @Operation(
            summary = "앱 버전 정책",
            description = "minimumVersion보다 낮은 앱은 업데이트 화면으로 막고, latestVersion보다 낮은 앱은 새 버전이 있다고 "
                    + "한 번 알린다. 버전은 1.6 또는 1.6.1 꼴이고 빈 자리는 0으로 읽는다. 로그인 전에도 부른다.")
    @ApiResponse(responseCode = "200", description = "정책")
    @ApiResponse(responseCode = "404", description = "정책이 없는 플랫폼")
    ResponseEntity<AppVersionResponse> policy(@Parameter(description = "ios") String platform);
}
