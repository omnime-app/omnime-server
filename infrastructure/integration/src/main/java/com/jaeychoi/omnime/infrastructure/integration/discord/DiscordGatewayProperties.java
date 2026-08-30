package com.jaeychoi.omnime.infrastructure.integration.discord;

import java.net.URI;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Discord Gateway 접속 설정.
 *
 * <p>{@code integration.oauth.discord} 블록에 넣지 않은 이유는 이것이 OAuth 흐름의 값이 아니기
 * 때문이다. 그 블록의 항목은 전부 동의·토큰·조회 주소이고 모든 제공자가 같은 모양으로 읽는다. 접속을
 * 유지하는 WebSocket은 Discord에만 있는 관심사라 {@code Provider} record에 항목을 더하면 나머지 두
 * 제공자가 영원히 비워 두는 칸이 하나 는다.
 *
 * <p>{@code enabled}의 기본값은 <b>켜짐</b>이다. 이 스위치는 켜는 장치가 아니라 개발 중에 끄는
 * 장치다 — 실제로 접속을 여는 조건은 {@code integration.oauth.discord.enabled}와 봇 토큰이고 둘 다
 * 기본이 비어 있으므로, 이 값이 켜져 있어도 자격 증명이 없는 환경에서는 아무 일도 일어나지 않는다.
 * 반대로 기본값을 꺼짐으로 두면 자격 증명을 다 채운 사람이 아무 메시지도 받지 못하면서 이유를 알 수
 * 없다 — 켜야 할 스위치가 둘이면 하나는 반드시 잊힌다.
 */
@ConfigurationProperties(prefix = "integration.discord.gateway")
record DiscordGatewayProperties(Boolean enabled, URI url) {

    /**
     * 버전과 인코딩을 주소에 박는다. 버전을 적지 않으면 Discord가 기본 버전을 올리는 날 프레임의 모양이
     * 조용히 바뀌고, {@code encoding=json}을 적지 않으면 우리가 읽지 못하는 etf가 올 수 있다.
     */
    private static final String DEFAULT_URL = "wss://gateway.discord.gg/?v=10&encoding=json";

    DiscordGatewayProperties {
        enabled = enabled == null || enabled;
        url = url == null ? URI.create(DEFAULT_URL) : url;
    }

    boolean isEnabled() {
        return Boolean.TRUE.equals(enabled);
    }

    /**
     * 세션을 이어 붙일 주소. READY가 준 {@code resume_gateway_url}은 호스트까지만 주므로 버전과 인코딩을
     * 우리 주소의 것과 같게 붙인다 — 여기서 버전이 갈리면 이어 붙인 세션만 다른 모양의 프레임을 받는다.
     */
    URI resumingAt(String resumeGatewayUrl) {
        if (resumeGatewayUrl == null || resumeGatewayUrl.isBlank()) {
            return url;
        }
        String base = resumeGatewayUrl.endsWith("/")
                ? resumeGatewayUrl.substring(0, resumeGatewayUrl.length() - 1)
                : resumeGatewayUrl;
        String query = url.getRawQuery();
        return URI.create(query == null || query.isEmpty() ? base : base + "/?" + query);
    }
}
