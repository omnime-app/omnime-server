package com.jaeychoi.omnime.infrastructure.ops;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 운영 채널 설정({@code ops}). 키에 채널 이름을 넣지 않는다 — 채널을 바꿔도 비밀값 이름은 그대로이고 바뀌는 것은 이 모듈의 어댑터다.
 *
 * @param botToken 운영 봇 토큰(비밀값 {@code OPS_BOT_TOKEN}). 메시지를 올리고 고친다
 * @param publicKey 버튼 요청의 서명을 확인할 공개 키(16진수, {@code OPS_BOT_PUBLIC_KEY})
 * @param inquiryChannelId 문의가 올라가는 방
 * @param reportChannelId 신고가 올라가는 방
 * @param apiBaseUrl 채널의 API 주소
 */
@ConfigurationProperties(prefix = "ops")
public record OpsProperties(
        String botToken, String publicKey, String inquiryChannelId, String reportChannelId, String apiBaseUrl) {

    boolean canPost() {
        return present(botToken) && present(inquiryChannelId) && present(reportChannelId);
    }

    boolean canVerify() {
        return present(publicKey);
    }

    private static boolean present(String value) {
        return value != null && !value.isBlank();
    }

    /** 비밀값이 로그에 새지 않게 있는지만 보인다. */
    @Override
    public String toString() {
        return "OpsProperties[botToken=" + (present(botToken) ? "set" : "missing") + ", publicKey="
                + (present(publicKey) ? "set" : "missing") + ", inquiryChannelId=" + inquiryChannelId
                + ", reportChannelId=" + reportChannelId + "]";
    }
}
