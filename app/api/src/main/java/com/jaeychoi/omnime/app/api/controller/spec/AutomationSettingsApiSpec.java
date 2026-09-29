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
                    입력 소스별·연동별 자동 처리 모드와 최소 신뢰도를 조회한다. 설정이 없으면 기본값(defaultMode AUTOMATIC, 재정의 없음)으로 만들어 돌려준다.
                    connectionOverrides의 키는 연동 id다 — 앱은 연동 목록과 이 값을 맞대어 줄마다 지금 설정을 그린다.
                    AUTOMATIC은 생성·변경을 확인 없이 반영하고 취소(삭제)는 어느 모드에서도 묻는다(reviewReason AUTOMATION_MODE). 새 일정은 AI가 읽은 성격의 종류가 꼭 하나일 때만 그 종류로 넣고, 없거나 여럿이면 묻는다(reviewReason CATEGORY_UNCLEAR). 변경이 대상의 모양 때문에 애매하면(여러 날 종일에 시각, 시각 없이 종일 풀기, 끝이 시작보다 앞, 반복 계열에 날짜 못 박기, 회차 겹침, 기념일에 시각) 묻는다(reviewReason CHANGE_UNCLEAR). MANUAL은 전부 확인이다.""")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    AutomationSettingsResponse get(Jwt accessToken);

    @Operation(
            summary = "자동화 설정 변경",
            description =
                    """
                    준 필드만 바꾼다. sourceOverrides와 connectionOverrides는 준 키만 갱신하고, 값이 null이면 그 재정의를 제거해 한 단계 위 설정을 따르게 한다.
                    모드는 연동 → 소스 → 기본 순으로 좁은 것이 이긴다. 같은 제공자를 여러 계정 연동할 수 있어(Slack 워크스페이스, Discord 서버) 소스 키 하나로는 그 둘을 가를 수 없다.
                    connectionOverrides의 키가 이 사용자의 연동이 아니면 404다. 값이 null인 항목은 재정의 제거라 그 검사를 건너뛴다 — 이미 끊긴 연동의 설정도 지울 수 있어야 한다.
                    모드는 AUTOMATIC·MANUAL 둘뿐이다. 그 밖의 값(옛 SEMI_AUTOMATIC 포함)은 400이다.""")
    @ApiResponse(responseCode = "200", description = "변경 성공")
    @ApiResponse(responseCode = "400", description = "모드가 AUTOMATIC·MANUAL이 아니거나, 모르는 출처 키다")
    @ApiResponse(responseCode = "404", description = "connectionOverrides가 이 사용자의 연동이 아닌 id를 가리킨다")
    AutomationSettingsResponse update(Jwt accessToken, AutomationSettingsPatchRequest request);
}
