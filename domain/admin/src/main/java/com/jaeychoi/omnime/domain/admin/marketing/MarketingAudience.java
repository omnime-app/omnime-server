package com.jaeychoi.omnime.domain.admin.marketing;

/**
 * 보내기 화면이 처음 여는 값. 받는 사람 수 둘과, 지금 보낼 수 있는지, 입력 상한이다.
 *
 * <p>상한을 서버가 내려주는 이유는 화면이 같은 숫자를 따로 들고 있으면 언젠가 어긋나기 때문이다 — 화면이 허락한
 * 글자 수를 서버가 튕기면 운영자는 무엇을 고쳐야 할지 모른다.
 */
public record MarketingAudience(
        long recipients,
        long testRecipients,
        QuietHours quietHours,
        boolean sendableNow,
        int titleMaxLength,
        int bodyMaxLength) {}
