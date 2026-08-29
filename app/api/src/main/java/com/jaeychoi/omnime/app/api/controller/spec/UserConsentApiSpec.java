package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.List;

import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.UserConsentController.ConsentResponse;
import com.jaeychoi.omnime.app.api.controller.UserConsentController.RecordConsentsRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "UserConsent", description = "온보딩 약관 동의 이력 기록·조회")
public interface UserConsentApiSpec {

    @Operation(
            summary = "약관 동의 일괄 기록",
            description =
                    "만 14세 이상/이용약관/개인정보 수집·이용 필수 3종이 모두 동의되지 않으면 아무 것도 저장하지 않고 거부한다. 동의한 약관 버전은 서버가 시행 중인 문서에서 정한다.")
    @ApiResponse(responseCode = "200", description = "기록 성공")
    @ApiResponse(responseCode = "400", description = "필수 동의 항목이 모두 agreed=true가 아님")
    List<ConsentResponse> record(Jwt accessToken, RecordConsentsRequest request);

    @Operation(summary = "동의 이력 조회", description = "타입별 가장 최근 동의 상태를 조회한다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    List<ConsentResponse> get(Jwt accessToken);
}
