package com.jaeychoi.omnime.domain.admin.marketing;

import java.util.UUID;

/**
 * 그 사람이 지금 광고성 푸시를 받기로 했는지 — 수신 동의가 있고 마케팅 푸시를 켜 두었는지.
 *
 * <p>판정은 이 모듈이 하지 않는다. 수신 설정은 {@code domain:user}의 것이고 그 판정은 이미 발송 경로의 정책
 * ({@code PushRecipientPolicy}의 {@code MARKETING} 갈래)에 있다. 받는 사람 수를 세는 쪽과 실제로 보내는 쪽이
 * <b>같은 판정</b>을 써야 화면의 숫자가 거짓말을 하지 않고, 동의 규칙이 두 곳에서 어긋나지 않는다. 엮는 일은
 * {@code app:api}가 한다.
 */
public interface MarketingConsent {

    boolean consents(UUID userId);
}
