package com.jaeychoi.omnime.infrastructure.appstore;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * App Store 거래 검증 설정({@code billing.app-store}).
 *
 * @param bundleId 우리 앱의 번들 ID. 다른 앱의 거래를 우리 것이라고 내미는 것을 막는다
 * @param appAppleId App Store Connect가 정한 앱 번호. <b>운영 거래를 검증할 때만</b> 필요하다 — 앱이
 *     출시되기 전에는 없으므로 비어 있으면 샌드박스(TestFlight) 거래만 받는다
 * @param onlineChecks 인증서가 폐기됐는지 Apple에 물을지. 운영에서는 켠다
 */
@ConfigurationProperties(prefix = "billing.app-store")
public record AppStoreProperties(String bundleId, Long appAppleId, boolean onlineChecks) {}
