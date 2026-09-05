package com.jaeychoi.omnime.app.api.controller.spec;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.AnalyticsEventController.EventBatchRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Analytics", description = "앱 행동 이벤트 수집")
public interface AnalyticsEventApiSpec {

    @Operation(
            summary = "행동 이벤트 배치 수집",
            description = "앱이 모아 둔 이벤트를 한 번에 받는다. clientEventId가 멱등키이고, 같은 값이 다시 오면 접힌다."
                    + " 쓸 수 없는 이벤트는 그 한 건만 빠지고 나머지는 저장된다 — 배치를 거절하면"
                    + " 클라이언트가 같은 배치를 영원히 다시 보낸다.")
    @ApiResponse(responseCode = "202", description = "접수함. 몇 건이 저장됐는지는 돌려주지 않는다")
    ResponseEntity<Void> record(Jwt accessToken, EventBatchRequest request);
}
