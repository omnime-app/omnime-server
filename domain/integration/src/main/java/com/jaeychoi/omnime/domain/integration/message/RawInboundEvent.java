package com.jaeychoi.omnime.domain.integration.message;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * 제공자가 보낸 웹훅 요청 그대로.
 *
 * <p>본문을 파싱하지 않고 <b>바이트</b>로 들고 다닌다. 제공자들이 서명을 원문 바이트 위에서 계산하므로,
 * 한 번 파싱해 다시 직렬화하면 공백이나 키 순서 하나 차이로 HMAC이 어긋난다. 무엇을 검증했는지와
 * 무엇을 읽었는지가 같은 바이트여야 서명이 의미를 갖는다.
 *
 * <p>헤더 이름은 소문자로 정규화해 담는다. HTTP 헤더는 대소문자를 구분하지 않는데 제공자 문서는
 * {@code X-Slack-Signature}처럼 적어 두고, 프록시나 HTTP/2 클라이언트는 소문자로 넘긴다.
 */
public record RawInboundEvent(String providerKey, byte[] body, Map<String, String> headers) {

    public RawInboundEvent {
        body = body == null ? new byte[0] : body.clone();
        headers = lowercaseNames(headers);
    }

    /** 이름의 대소문자는 보지 않는다. 없으면 빈 값이다. */
    public Optional<String> header(String name) {
        return Optional.ofNullable(headers.get(name.toLowerCase(Locale.ROOT)));
    }

    /** 서명을 계산할 때 쓴 것과 같은 바이트. 호출자가 고쳐도 원본은 그대로다. */
    @Override
    public byte[] body() {
        return body.clone();
    }

    /** 파싱용. 서명 계산에는 이 문자열이 아니라 {@link #body()}를 쓴다. */
    public String bodyAsText() {
        return new String(body, StandardCharsets.UTF_8);
    }

    private static Map<String, String> lowercaseNames(Map<String, String> headers) {
        if (headers == null || headers.isEmpty()) {
            return Map.of();
        }
        Map<String, String> lowercased = new LinkedHashMap<>();
        headers.forEach((name, value) -> {
            if (name != null && value != null) {
                lowercased.put(name.toLowerCase(Locale.ROOT), value);
            }
        });
        return Map.copyOf(lowercased);
    }
}
