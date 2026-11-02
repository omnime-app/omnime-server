package com.jaeychoi.omnime.app.api.controller;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.MarketingPushOpenApiSpec;
import com.jaeychoi.omnime.domain.admin.marketing.RecordMarketingPushOpen;

import lombok.RequiredArgsConstructor;

/**
 * 앱이 광고성 푸시를 눌러 열었다고 알리는 자리. 캠페인별 열람 수가 된다.
 *
 * <p>늘 204다. 센 것과 세지 않은 것(받는 사람이 아님·닿지 않음·이미 셈)을 가르지 않는다 — 앱은 결과를 쓸 일이 없고,
 * 가르면 남의 캠페인 id가 있는지를 알려 주게 된다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/marketing-pushes")
public class MarketingPushOpenController implements MarketingPushOpenApiSpec {

    private final RecordMarketingPushOpen recordMarketingPushOpen;

    @Override
    @PostMapping("/{campaignId}/opens")
    public ResponseEntity<Void> opened(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID campaignId) {
        recordMarketingPushOpen.record(AuthenticatedUserId.of(accessToken), campaignId);
        return ResponseEntity.noContent().build();
    }
}
