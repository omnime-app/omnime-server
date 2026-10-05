package com.jaeychoi.omnime.app.api.controller.spec;

import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.AutomationSettingsController.AutomationSettingsPatchRequest;
import com.jaeychoi.omnime.app.api.controller.AutomationSettingsController.AutomationSettingsResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "AutomationSettings", description = "AI 자동 처리 모드 설정 조회·변경")
public interface AutomationSettingsApiSpec {

    @Operation(
            summary = "자동화 설정 조회",
            description =
                    """
                    입력 소스별 자동 처리 모드와 최소 신뢰도를 조회한다. 설정이 없으면 기본값(defaultMode MANUAL, 재정의 없음)으로 만들어 돌려준다.
                    메신저 연동의 반영 방식은 여기 없다 — 연동이 모임에 붙으며 연동마다 automationMode를 든다(GET /v1/integrations, PATCH /v1/teams/{teamId}/integrations/{id}). 최소 신뢰도는 연동한 사람의 이 값을 쓴다.
                    AUTOMATIC은 생성·변경을 확인 없이 반영하고 취소(삭제)는 어느 모드에서도 묻는다(reviewReason AUTOMATION_MODE). 새 일정은 AI가 읽은 성격의 종류가 꼭 하나일 때만 그 종류로 넣고, 없거나 여럿이면 묻는다(reviewReason CATEGORY_UNCLEAR). 변경이 대상의 모양 때문에 애매하면(여러 날 종일에 시각, 시각 없이 종일 풀기, 끝이 시작보다 앞, 반복 계열에 날짜 못 박기, 회차 겹침, 기념일에 시각) 묻는다(reviewReason CHANGE_UNCLEAR). MANUAL은 전부 확인이다.""")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    AutomationSettingsResponse get(Jwt accessToken);

    @Operation(
            summary = "자동화 설정 변경",
            description =
                    """
                    준 필드만 바꾼다. sourceOverrides는 준 키만 갱신하고, 값이 null이면 그 재정의를 제거해 기본 모드를 따르게 한다.
                    모드는 AUTOMATIC·MANUAL 둘뿐이다. 그 밖의 값(옛 SEMI_AUTOMATIC 포함)은 400이다.""")
    @ApiResponse(responseCode = "200", description = "변경 성공")
    @ApiResponse(responseCode = "400", description = "모드가 AUTOMATIC·MANUAL이 아니거나, 모르는 출처 키다")
    AutomationSettingsResponse update(Jwt accessToken, AutomationSettingsPatchRequest request);
}
