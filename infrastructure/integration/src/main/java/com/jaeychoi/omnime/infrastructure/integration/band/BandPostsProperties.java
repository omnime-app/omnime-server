package com.jaeychoi.omnime.infrastructure.integration.band;

import java.net.URI;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 밴드 글 목록({@code GET /v2/band/posts}) 설정.
 *
 * <p>{@code integration.oauth.naver-band} 블록에 넣지 않은 이유는 {@code DiscordGatewayProperties}와 같다 — 그
 * 블록은 모든 제공자가 같은 모양으로 읽는 동의·토큰·조회 주소이고, 글을 주기적으로 읽는 것은 밴드에만 있는
 * 관심사다.
 *
 * @param url 글 목록 주소
 * @param locale 문서상 필수 파라미터. 응답 글의 언어가 아니라 지역·언어 표기다(예: {@code ko_KR})
 */
@ConfigurationProperties(prefix = "integration.band.posts")
record BandPostsProperties(URI url, String locale) {

    BandPostsProperties {
        url = url == null ? URI.create("https://openapi.band.us/v2/band/posts") : url;
        locale = locale == null || locale.isBlank() ? "ko_KR" : locale;
    }
}
