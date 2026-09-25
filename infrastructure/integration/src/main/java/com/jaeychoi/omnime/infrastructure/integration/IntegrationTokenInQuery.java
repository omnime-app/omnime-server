package com.jaeychoi.omnime.infrastructure.integration;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

import org.springframework.web.util.UriComponentsBuilder;

/**
 * 접근 토큰을 쿼리 파라미터로 받는 제공자(밴드 {@code access_token})를 부를 때 쓴다.
 *
 * <p><b>요청 주소가 곧 비밀이다.</b> 연결이 끊기면 Spring은 {@code "I/O error on GET request for \"<주소>\""}처럼 주소를
 * 예외 메시지에 넣는다. 지금 버전은 쿼리를 떼고 넣지만, 그 동작은 우리가 정한 것이 아니고 원인 예외의 메시지·스택까지
 * 같다는 보장도 없다. 그래서 이 제공자의 예외는 {@link #redact}로 한 번 더 가린 메시지만 옮기고 원래 예외는 달지 않는다.
 */
public final class IntegrationTokenInQuery {

    private static final Pattern TOKEN_VALUE = Pattern.compile("(access_token=)[^&\"\\s]+");

    private IntegrationTokenInQuery() {}

    /** {@code base} 뒤에 토큰을 붙인 주소. 값은 퍼센트 인코딩한다(auth-rules: 직접 인코딩). */
    public static URI withToken(URI base, String parameter, String accessToken) {
        return UriComponentsBuilder.fromUri(base)
                .queryParam(parameter, URLEncoder.encode(accessToken, StandardCharsets.UTF_8))
                .build(true)
                .toUri();
    }

    /** 메시지 안의 {@code access_token=값}을 {@code access_token=***}로 바꾼다. */
    public static String redact(String message) {
        return message == null ? null : TOKEN_VALUE.matcher(message).replaceAll("$1***");
    }
}
