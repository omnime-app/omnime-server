package com.jaeychoi.omnime.app.api.controller.spec;

import com.jaeychoi.omnime.app.api.controller.PolicyController.PolicyResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Policy", description = "이용약관·개인정보 처리방침 문서 조회")
@SecurityRequirements // 인증 없이 호출한다
public interface PolicyApiSpec {

    @Operation(summary = "현재 시행 중인 정책 문서 조회", description = "약관 종류(kebab-case 경로)로 지금 시행 중인 버전을 돌려준다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "해당 종류의 시행 중인 정책 문서가 없음")
    PolicyResponse current(String type);
}
