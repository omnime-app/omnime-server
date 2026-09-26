package com.jaeychoi.omnime.infrastructure.integration;

import java.net.URI;
import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.http.HttpMethod;

/**
 * 연동 제공자별 OAuth 설정과 토큰 암호화 키.
 *
 * <p>엔드포인트를 설정으로 받는 이유는 제공자를 코드 없이 늘리기 위해서다. 카탈로그 행을 더하고 여기에
 * 블록 하나를 더하면 새 제공자가 붙는다.
 *
 * <p>{@code publicBaseUrl}은 <b>우리 서버가 인터넷에서 불리는 주소</b>다. 제공자 블록이 아니라 여기에
 * 있는 이유는 그것이 제공자의 주소가 아니라 우리 주소이기 때문이다 — 블록 안의 나머지 URL은 전부
 * 제공자 소유이고, 우리 주소를 제공자 수만큼 적어 두면 호스트가 바뀌는 날 하나를 빠뜨린다. 수신
 * 경로는 {@code /v1/integrations/&#123;providerKey&#125;/events} 한 벌이므로 {@link #eventsUrl}이
 * 조립한다.
 */
@ConfigurationProperties(prefix = "integration")
public record IntegrationProperties(
        URI publicBaseUrl, Duration stateTtl, Duration refreshLeeway, Map<String, Provider> oauth) {

    /**
     * {@code scopes}는 좁게 유지한다. {@code spark:all} 같은 포괄 스코프는 동의 화면을 무섭게 만들고
     * 개인정보처리방침이 설명해야 할 범위를 함께 넓힌다.
     *
     * <p>{@code signingSecret}은 웹훅 요청이 제공자에게서 왔는지 확인하는 데 쓴다. Slack Events API가
     * client secret이 아닌 별도 비밀값으로 서명하므로 따로 받는다({@code SlackInboundEventGateway}).
     * 이 값이 비면 수신 경로에는 신원을 세울 근거가 하나도 없으므로 어떤 요청도 통과시키지 않는다 —
     * 설정되지 않은 것과 서명이 어긋난 것을 같은 실패로 다룬다({@link #signingSecret(String)}). 웹훅
     * 서명 방식이 다른 제공자는 비워 둔다.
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
     * <p>{@code webhooksUrl}과 {@code messageUrl}은 <b>웹훅으로 메시지를 받는 제공자</b>에게 채운다.
     * 앞의 것은 등록을 만들고 지우는 곳이고({@code POST} / {@code DELETE .../&#123;webhookId&#125;}),
     * 뒤의 것은 이벤트에 본문이 실려 오지 않는 제공자가 본문을 다시 물을 곳이다. Webex가 둘 다
     * 쓴다 — 방 메시지가 암호화돼 있어 Webex가 우리 토큰 없이 복호화하지 못하므로 id만 보내 온다.
     * 이벤트에 본문이 함께 오는 제공자는 {@code messageUrl}을 비워 둔다.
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
            URI webhooksUrl,
            String messageUrl,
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
     */
    public record Dialect(
            String responseType,
            String scopeParameter,
            String scopeSeparator,
            String accountMethod,
            String revokeMethod,
            String revokeClientIdParameter,
            String revokeTokenParameter,
            String tokenMethod,
            String tokenClientAuth,
            String accessTokenParameter) {

        public Dialect {
            scopeParameter = isBlank(scopeParameter) ? "scope" : scopeParameter;
            // 공백은 OAuth 기본이고 Slack만 쉼표를 쓴다. isBlank로 판정하면 공백 설정이 기본값으로
            // 되돌아가므로 여기서는 길이만 본다.
            scopeSeparator = scopeSeparator == null || scopeSeparator.isEmpty() ? " " : scopeSeparator;
            accountMethod = isBlank(accountMethod) ? "GET" : accountMethod;
            revokeMethod = isBlank(revokeMethod) ? "DELETE" : revokeMethod;
            tokenMethod = isBlank(tokenMethod) ? "POST" : tokenMethod;
            tokenClientAuth = isBlank(tokenClientAuth) ? "form" : tokenClientAuth;
        }

        /** 블록이 {@code dialect}를 적지 않았을 때. 기존 제공자의 동작이 그대로 나오는 조합이다. */
        static Dialect defaults() {
            return new Dialect(null, null, null, null, null, null, null, null, null, null);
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

        /**
         * 토큰 요청을 GET으로 보내는 제공자. 밴드는 {@code GET /oauth2/token?grant_type=...&code=...}이고 본문이 없다 —
         * 그때 파라미터는 쿼리로 간다. 기본은 form 본문을 싣는 POST다.
         */
        public boolean requestsTokensWithGet() {
            return "GET".equalsIgnoreCase(tokenMethod);
        }

        /**
         * client id·secret을 {@code Authorization: Basic base64(id:secret)}으로 보내는 제공자(밴드). 기본은 form 본문의
         * {@code client_id}·{@code client_secret}이다. Basic이면 본문·쿼리에는 싣지 않는다 — 문서에 없는 자리다.
         */
        public boolean authenticatesClientWithBasic() {
            return "basic".equalsIgnoreCase(tokenClientAuth);
        }

        /**
         * API가 접근 토큰을 {@code Authorization: Bearer} 헤더가 아니라 이 이름의 쿼리 파라미터로 받는 제공자(밴드
         * {@code access_token}). 비어 있으면 헤더로 보낸다. 쿼리에 토큰이 실리면 요청 주소가 곧 비밀이다 — 주소가 찍히는
         * 예외 메시지를 그대로 남기지 않는다({@link IntegrationTokenInQuery}).
         */
        public boolean sendsAccessTokenInQuery() {
            return !isBlank(accessTokenParameter);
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

    /**
     * 수신 경로가 쓸 서명 비밀값. 제공자가 꺼져 있거나 값이 없으면 비어 있다.
     *
     * <p><b>{@link #provider(String)}를 쓰지 않는다.</b> 그쪽은 OAuth 자격 증명까지 갖춰졌는지 함께 보고
     * 아니면 {@link IllegalStateException}을 던지는데, 웹훅을 받는 데에는 client id도 secret도 필요
     * 없다 — 필요한 것은 이 값 하나다. 그 예외가 인증 없이 열린 수신 문까지 올라가면 500이 나가고,
     * 그러면 헤더만 붙여 두드려 본 익명 호출자가 상태 코드 하나로 이 서버에 그 제공자가 설정돼 있는지를
     * 알아낸다. 여기서는 없음을 값으로 돌려주고, 부르는 쪽이 그것을 서명이 틀린 것과 같은 결과로 다룬다.
     */
    public Optional<String> signingSecret(String key) {
        return enabled(key).map(Provider::signingSecret).filter(secret -> !isBlank(secret));
    }

    /**
     * 이벤트에 본문이 실려 오지 않는 제공자가 본문을 다시 물을 주소. 같은 이유로 OAuth 자격 증명을 함께
     * 요구하지 않는다 — 본문을 부를 때 쓰는 것은 연동에 저장된 사용자 토큰이지 client secret이 아니다.
     */
    public Optional<String> messageUrl(String key) {
        return enabled(key).map(Provider::messageUrl).filter(url -> !isBlank(url));
    }

    /** 켜져 있는 제공자 블록. 자격 증명이 갖춰졌는지는 보지 않는다. */
    private Optional<Provider> enabled(String key) {
        Provider config = oauth == null ? null : oauth.get(key);
        return config != null && config.enabled() ? Optional.of(config) : Optional.empty();
    }

    /**
     * 제공자에게 "여기로 보내라"고 알려 줄 우리 수신 주소. 경로는 {@code IntegrationEventController}가
     * 여는 것과 같은 한 벌이라 여기서 조립한다 — 제공자마다 전체 주소를 따로 적어 두면 호스트가 바뀌는
     * 날 하나가 옛 주소로 남고, 그 방의 메시지만 조용히 오지 않는다.
     */
    public URI eventsUrl(String providerKey) {
        if (publicBaseUrl == null) {
            throw new IllegalStateException("integration.public-base-url is required to register " + providerKey
                    + " webhooks but is not configured");
        }
        String base = publicBaseUrl.toString();
        String trimmed = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
        return URI.create(trimmed + "/v1/integrations/" + providerKey + "/events");
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /** 하나라도 켜져 있으면 토큰이 저장될 수 있다는 뜻이고, 그러면 암호화 키가 반드시 있어야 한다. */
    public boolean hasEnabledProvider() {
        return oauth != null && oauth.values().stream().anyMatch(Provider::enabled);
    }
}
