package com.jaeychoi.omnime.app.api.controller.spec;

import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.NotificationSettingsController.NotificationSettingsPatchRequest;
import com.jaeychoi.omnime.app.api.controller.NotificationSettingsController.NotificationSettingsResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "NotificationSettings", description = "알림 수신 설정 조회·변경")
public interface NotificationSettingsApiSpec {

    @Operation(
            summary = "알림 설정 조회",
            description = "푸시 마스터 스위치와 갈래별 수신 여부, 마케팅 동의 시각을 조회한다."
                    + " 갈래는 일곱이다 — requestedAnalysis(직접 요청한 분석 결과),"
                    + " eventReminder(일정 시작 전), heldRequest(보관함·한도), sharedChallenge(함께하는 챌린지),"
                    + " team(모임 — 가입 신청·승인·거절, 참여·내보냄, 모임장 넘김, 삭제·되살림, 곧 종료,"
                    + " 모임에 연동한 메신저에서 찾은 일정), 옛 connectedSource(연동 일정)는 없앴다,"
                    + " shiftOvertimeAsk(근무 종료 후 연장 여부 묻기 — 근무가 끝나면 '연장 근무를 했나요?', 기본 켬),"
                    + " marketingPush(광고성 정보를 푸시로도 받을지)."
                    + " marketingPush는 수신 동의(marketingAgreedAt)가 있어야 의미가 있다 — 동의가 없으면 켜져 있어도 보내지 않는다."
                    + " pushEnabled가 false면 갈래 값과 무관하게 아무것도 보내지 않는다."
                    + " marketingAgreedAt이 있으면 수신 동의 상태다. 설정이 없으면 기본값으로 만들어 돌려준다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    NotificationSettingsResponse get(Jwt accessToken);

    @Operation(
            summary = "알림 설정 변경",
            description = "준 필드만 바꾼다. null인 필드는 값을 유지한다."
                    + " 마스터를 껐다 켜도 갈래별 선택은 그대로 남는다 — 끄기 전 상태로 돌아온다."
                    + " marketingEnabled를 켜면 서버가 동의 시각을 찍고 끄면 비운다.")
    @ApiResponse(responseCode = "200", description = "변경 성공")
    NotificationSettingsResponse update(Jwt accessToken, NotificationSettingsPatchRequest request);
}
