package com.jaeychoi.omnime.infrastructure.security;

import java.net.URI;
import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.http.HttpMethod;

/**
 * 연동 제공자별 OAuth 설정과 토큰 암호화 키.
 *
 * <p>엔드포인트를 설정으로 받는 이유는 제공자를 코드 없이 늘리기 위해서다. 카탈로그 행을 더하고 여기에
 * 블록 하나를 더하면 새 제공자가 붙는다.
 */
@ConfigurationProperties(prefix = "integration")
public record IntegrationProperties(
        String encryptionKey, Duration stateTtl, Duration refreshLeeway, Map<String, Provider> oauth) {

    /**
     * {@code scopes}는 좁게 유지한다. {@code spark:all} 같은 포괄 스코프는 동의 화면을 무섭게 만들고
     * 개인정보처리방침이 설명해야 할 범위를 함께 넓힌다.
     *
     * <p>{@code signingSecret}은 아직 아무도 읽지 않는다. Slack Events API가 웹훅 서명을 client secret이
     * 아닌 별도 비밀값으로 검증하므로, 수신 엔드포인트를 붙일 때 설정 항목부터 다시 만들지 않도록
     * 자리를 먼저 둔다. 다른 제공자는 비워 둔다.
     *
     * <p>{@code roomsUrl}에는 페이지 크기 같은 제공자별 질의까지 함께 넣는다. 주소를 통째로 설정이
     * 소유해야 제공자를 늘릴 때 코드가 그대로다.
     *
     * <p>{@code channelsUrl}은 연동 하나가 계정이 아니라 <b>그 계정이 고른 공간</b>을 뜻하는 제공자에게
     * 채운다. Discord 연동 하나는 봇이 들어간 서버(길드) 하나이고 메시지가 오가는 곳은 그 안의 채널이다.
     * {@code {roomId}} 자리에는 연동 행의 {@code externalAccountId}(길드 id)가 들어가므로 사용자가 속한
     * 공간 목록을 먼저 물을 필요가 없다. 비어 있으면 {@code roomsUrl}의 항목이 곧 방이다(Webex·Slack).
     *
     * <p>{@code botToken}은 사용자 토큰으로는 열리지 않는 목록을 <b>앱 자신의 토큰</b>으로 읽어야 하는
     * 제공자용이다. Discord 채널 목록이 그렇다. 연동별 값이 아니라 앱 전역 값 하나이므로 사용자마다
     * 달라지지 않고, 저장도 하지 않는다 — 설정에서 읽어 요청 헤더로만 쓴다. 다른 제공자는 비워 둔다.
     *
     * <p>{@code authorizeParameters}는 그 제공자 문서가 규정하는 <b>추가</b> authorize 파라미터다.
     * Discord의 {@code permissions}가 여기 들어간다. 공통 다섯 개(response_type·client_id·redirect_uri·
     * scope·state) 밖의 것은 제공자마다 다르고, 표준이라는 이유로 얹으면 안 되므로(.agent/auth-rules.md)
     * 무엇을 더 보낼지는 각 블록이 문서를 보고 직접 밝힌다. 적지 않은 제공자에게는 아무것도 더 보내지
     * 않는다.
     */
    public record Provider(
            boolean enabled,
            String clientId,
            String clientSecret,
            URI redirectUri,
            URI authorizeUrl,
            URI tokenUrl,
            URI revokeUrl,
            URI accountUrl,
            URI roomsUrl,
            String channelsUrl,
            List<String> scopes,
            Map<String, String> authorizeParameters,
            String signingSecret,
            String botToken,
            Dialect dialect) {

        public Provider {
            dialect = dialect == null ? Dialect.defaults() : dialect;
            // 순서를 지킨다. authorize URL의 파라미터 순서가 설정을 읽은 사람이 기대하는 순서와
            // 같아야 눈으로 대조할 수 있다. Map.copyOf는 순서를 버린다.
            authorizeParameters = authorizeParameters == null
                    ? Map.of()
                    : Collections.unmodifiableMap(new LinkedHashMap<>(authorizeParameters));
        }

        /** 방이 계정이 아니라 이 연동이 가리키는 설치 대상 안에 있는 제공자인지. */
        public boolean listsRoomsInsideTheInstallation() {
            return !isBlank(channelsUrl);
        }
    }

    /**
     * 같은 authorization code 흐름을 제공자마다 조금씩 다르게 말한다. 그 차이를 여기 모아 두면 제공자를
     * 늘릴 때 어댑터 클래스가 아니라 설정 블록 하나가 는다.
     *
     * <p>기본값은 <b>가장 흔한 형태</b>이지 "표준"이 아니다. {@code responseType}에만 기본값이 없는 것은
     * 의도적이다 — 제공자 문서에 있는 파라미터만 보낸다는 규칙(.agent/auth-rules.md)에 따라, 보낼지
     * 말지는 각 블록이 문서를 보고 직접 밝혀야 한다. Slack authorize 문서에는 이 파라미터가 없다.
     *
     * <p>{@code roomsInRootArray}는 응답의 <b>모양</b> 차이다. Webex({@code items})와 Slack
     * ({@code channels})은 배열을 객체로 감싸지만 Discord {@code /users/@me/guilds}는 최상위가 배열이라
     * 같은 DTO로 읽히지 않는다. 방언으로 둔 이유는 나머지가 전부 같기 때문이다 — 제공자마다 조회
     * 클래스를 따로 만들 만한 차이가 아니다. 채널 목록({@code channels-url})은 언제나 최상위 배열이라
     * 이 값을 보지 않는다.
     */
    public record Dialect(
            String responseType,
            String scopeParameter,
            String scopeSeparator,
            String accountMethod,
            String revokeMethod,
            String revokeClientIdParameter,
            String revokeTokenParameter,
            boolean roomsInRootArray) {

        public Dialect {
            scopeParameter = isBlank(scopeParameter) ? "scope" : scopeParameter;
            // 공백은 OAuth 기본이고 Slack만 쉼표를 쓴다. isBlank로 판정하면 공백 설정이 기본값으로
            // 되돌아가므로 여기서는 길이만 본다.
            scopeSeparator = scopeSeparator == null || scopeSeparator.isEmpty() ? " " : scopeSeparator;
            accountMethod = isBlank(accountMethod) ? "GET" : accountMethod;
            revokeMethod = isBlank(revokeMethod) ? "DELETE" : revokeMethod;
        }

        /** 블록이 {@code dialect}를 적지 않았을 때. 기존 제공자의 동작이 그대로 나오는 조합이다. */
        static Dialect defaults() {
            return new Dialect(null, null, null, null, null, null, null, false);
        }

        /** 문서가 이 파라미터를 규정하지 않는 제공자에게는 보내지 않는다. */
        public boolean sendsResponseType() {
            return !isBlank(responseType);
        }

        /** 폐기 요청에 client id를 실을 파라미터 이름. 비어 있으면 싣지 않는다. */
        public boolean sendsClientIdOnRevoke() {
            return !isBlank(revokeClientIdParameter);
        }

        /**
         * RFC 7009 폐기는 토큰을 Authorization 헤더가 아니라 form 본문의 파라미터로 받는다. Discord가
         * 그렇고 client id·secret도 같은 본문에 함께 실린다. 이 이름이 비어 있으면 기존대로 헤더로 보낸다.
         */
        public boolean sendsTokenInRevokeBody() {
            return !isBlank(revokeTokenParameter);
        }

        public HttpMethod accountHttpMethod() {
            return HttpMethod.valueOf(accountMethod);
        }

        public HttpMethod revokeHttpMethod() {
            return HttpMethod.valueOf(revokeMethod);
        }
    }

    /**
     * 자격 증명이 비어 있는지도 여기서 본다. 기동에서 막지 않는 이유는 소셜 로그인 client id와 같다 —
     * 개발·테스트 환경은 이 값들 없이도 떠야 한다. 대신 실제로 쓰는 순간 무엇이 비었는지 말해 준다.
     */
    public Provider provider(String key) {
        Provider config = oauth == null ? null : oauth.get(key);
        if (config == null || !config.enabled()) {
            throw new IllegalStateException("No enabled OAuth configuration for integration provider: " + key);
        }
        if (isBlank(config.clientId()) || isBlank(config.clientSecret()) || config.redirectUri() == null) {
            throw new IllegalStateException(
                    "integration.oauth." + key + " is enabled but client-id, client-secret or redirect-uri is missing");
        }
        return config;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /** 하나라도 켜져 있으면 토큰이 저장될 수 있다는 뜻이고, 그러면 암호화 키가 반드시 있어야 한다. */
    public boolean hasEnabledProvider() {
        return oauth != null && oauth.values().stream().anyMatch(Provider::enabled);
    }
}
