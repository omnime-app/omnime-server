package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "MarketingPushes", description = "광고성 푸시를 눌러 연 것 알리기")
public interface MarketingPushOpenApiSpec {

    @Operation(
            summary = "광고성 푸시 열람 알리기",
            description =
                    """
                    광고성 푸시(payload type=marketing)를 눌러 앱을 열었을 때 payload의 campaignId로 한 번 부른다.
                    서버는 이 사람이 그 캠페인의 받는 사람이고 실제로 닿았을 때만, 한 사람에 한 번 센다 — 여러 번 불러도
                    한 번이다. 세지 않은 경우(받는 사람이 아님·닿지 않음·이미 셈)도 204다. 본문은 없다.
                    """)
    @ApiResponse(responseCode = "204", description = "받음")
    @ApiResponse(responseCode = "400", description = "campaignId가 UUID가 아님")
    @ApiResponse(responseCode = "401", description = "로그인하지 않음")
    ResponseEntity<Void> opened(Jwt accessToken, UUID campaignId);
}
