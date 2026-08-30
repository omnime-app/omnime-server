package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.Map;

import org.springframework.http.ResponseEntity;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Integration Events", description = "연동한 메신저가 보내는 메시지 수신")
public interface IntegrationEventApiSpec {

    @Operation(
            summary = "메신저 이벤트 수신",
            description = "제공자가 직접 부르는 주소다. 앱은 부르지 않는다."
                    + " 로그인 토큰이 없는 요청이므로 신원은 서명 검증으로만 선다 — 서명은 알고리즘도 헤더도 키의 출처도"
                    + " 제공자마다 달라 제공자별 어댑터가 검증한다."
                    + " 본문은 파싱하지 않고 원문 바이트 그대로 검증에 쓴다. 파싱 후 재직렬화하면 HMAC이 어긋난다."
                    + " 사용자가 고르지 않은 대화방의 메시지는 조용히 버리고, 같은 메시지는 재전송이 와도 한 번만 저장한다.")
    @ApiResponse(responseCode = "200", description = "받았다. 주소 확인 요청이면 제공자가 요구한 응답 본문이 실린다")
    @ApiResponse(responseCode = "401", description = "서명이 서지 않았다. 사유는 알려 주지 않는다")
    @ApiResponse(responseCode = "404", description = "수신을 받는 provider가 아니다")
    ResponseEntity<String> receive(String providerKey, byte[] body, Map<String, String> headers);
}
