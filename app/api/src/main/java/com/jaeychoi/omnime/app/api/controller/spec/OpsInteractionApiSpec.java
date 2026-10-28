package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.Map;

import org.springframework.http.ResponseEntity;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Ops", description = "운영 채널의 버튼·창 수신")
public interface OpsInteractionApiSpec {

    @Operation(
            summary = "운영 채널 상호작용 수신",
            description = "운영 채널(지금은 Discord)이 직접 부르는 주소다. 앱은 부르지 않는다."
                    + " 로그인 토큰이 없으므로 신원은 서명(Ed25519, 시각 + 본문 원문)으로만 서고, 누른 사람은 운영자 짝으로만 믿는다."
                    + " 몇 초 안에 응답해야 하므로 바로 \"처리 중\"이나 창을 돌려주고, 실행 결과는 누른 사람에게만 보이는 한 줄로 뒤이어 간다.")
    @ApiResponse(responseCode = "200", description = "받았다. 채널이 기대하는 응답 본문이 실린다")
    @ApiResponse(responseCode = "401", description = "서명이 서지 않았다. 사유는 알려 주지 않는다")
    ResponseEntity<String> interact(byte[] body, Map<String, String> headers);
}
