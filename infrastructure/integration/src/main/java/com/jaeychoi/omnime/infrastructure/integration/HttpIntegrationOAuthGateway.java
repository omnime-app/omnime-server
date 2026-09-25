package com.jaeychoi.omnime.infrastructure.integration;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationOAuthGateway;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationRefreshRejectedException;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationTokenExchangeFailedException;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationTokens;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 표준 authorization code 흐름을 설정대로 수행한다. 제공자마다 클래스를 만들지 않는 이유는 차이가
 * 엔드포인트·스코프와 {@link IntegrationProperties.Dialect}에 담긴 몇 가지 방언뿐이기 때문이다.
 *
 * <p>client secret은 이 모듈 안에서만 존재한다. 앱은 authorize URL만 받고 토큰 교환은 서버가 한다.
 *
 * <p>토큰·코드는 로그에 남기지 않는다. 남는 것은 제공자 키와 상태 코드, 그리고 제공자가 준 OAuth 오류
 * 코드뿐이다 — 오류 코드가 없으면 실패 원인을 좁힐 수 없다.
 */
@Slf4j
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class HttpIntegrationOAuthGateway implements IntegrationOAuthGateway {

    /**
     * "이 리프레시 토큰은 끝났다"로 읽을 오류 코드. {@code invalid_grant}는 RFC 6749와 Webex가,
     * {@code invalid_refresh_token}("The given refresh token is invalid.")은 Slack이 쓴다. 나머지 실패는
     * 설정 오류이거나 제공자 사정이므로 연동을 재동의 상태로 내릴 근거가 되지 않는다.
     */
    private static final Set<String> DEAD_REFRESH_TOKEN_ERRORS = Set.of("invalid_grant", "invalid_refresh_token");

    private final RestClient restClient;
    private final IntegrationProperties properties;

    /**
     * 값은 직접 퍼센트 인코딩한다. {@code UriComponentsBuilder.encode()}는 query 값의 {@code :}와
     * {@code /}를 예약문자로 보지 않아 그대로 남기는데, 제공자 문서는 URL 인코딩된 파라미터를 요구한다.
     *
     * <p>파라미터 이름과 스코프 구분자를 설정에서 받는 이유는 같은 흐름을 제공자마다 다르게 말하기
     * 때문이다. Slack은 사용자 스코프를 {@code user_scope}에 쉼표로 받고 {@code response_type}을 문서에
     * 두지 않았다 — 봇 스코프를 뜻하는 {@code scope}로 보내면 거절당하지 않은 채로 봇 토큰이 발급되고,
     * 봇은 채널에 초대되기 전에는 아무것도 읽지 못한다.
     *
     * <p>공통 다섯 개 밖의 파라미터는 {@code authorize-parameters}가 소유한다. Discord는 같은 동의
     * 화면에서 봇까지 넣는 흐름이라 {@code permissions}를 함께 보내야 하는데, 그 값이 무엇을 뜻하는지는
     * 제공자마다 다르므로 코드가 아니라 설정이 정한다. 적지 않은 제공자에게는 아무것도 더 붙지 않으니
     * Webex·Slack의 URL은 그대로다.
     *
     * <p><b>스코프가 비면 스코프 파라미터를 보내지 않는다.</b> 밴드는 권한을 콘솔에서 정하고 authorize 문서에 스코프
     * 파라미터가 없다. {@code state}는 밴드 문서에도 없지만 보낸다 — 요청과 콜백을 짝짓는 유일한 값이라 이 흐름이
     * 성립하지 않는다. RFC 6749 표준 값이고 밴드도 표준 인가 코드 흐름이다. 되돌려 주지 않는 것이 실제 로그인에서
     * 드러나면 콜백이 {@code InvalidAuthorizationStateException}으로 떨어지므로 그때 다른 자리로 옮긴다.
     */
    @Override
    public URI authorizeUrl(String providerKey, String state) {
        IntegrationProperties.Provider provider = properties.provider(providerKey);
        IntegrationProperties.Dialect dialect = provider.dialect();

        UriComponentsBuilder builder = UriComponentsBuilder.fromUri(provider.authorizeUrl());
        if (dialect.sendsResponseType()) {
            builder.queryParam("response_type", encoded(dialect.responseType()));
        }
        builder.queryParam("client_id", encoded(provider.clientId()))
                .queryParam("redirect_uri", encoded(provider.redirectUri().toString()));
        if (provider.scopes() != null && !provider.scopes().isEmpty()) {
            builder.queryParam(
                    dialect.scopeParameter(), encoded(String.join(dialect.scopeSeparator(), provider.scopes())));
        }
        builder.queryParam("state", encoded(state));
        provider.authorizeParameters().forEach((name, value) -> builder.queryParam(name, encoded(value)));
        return builder.build(true).toUri();
    }

    /**
     * {@code UriUtils.encodeQueryParam}은 RFC 3986에서 query에 허용되는 {@code :}와 {@code /}를 그대로
     * 남긴다. 문서가 URL 인코딩을 요구하므로 예약문자까지 모두 바꾼다. {@code URLEncoder}가 공백에
     * 쓰는 {@code +}는 OAuth가 쓰는 {@code %20}으로 되돌린다.
     */
    private static String encoded(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    @Override
    public IntegrationTokens exchangeCode(String providerKey, String code) {
        IntegrationProperties.Provider provider = properties.provider(providerKey);

        MultiValueMap<String, String> grant = new LinkedMultiValueMap<>();
        grant.add("grant_type", "authorization_code");
        grant.add("code", code);
        // 밴드의 GET 토큰 요청 문서는 grant_type·code 두 개뿐이다. 나머지 제공자는 form에 redirect_uri를 싣는다.
        if (!provider.dialect().requestsTokensWithGet()) {
            grant.add("redirect_uri", provider.redirectUri().toString());
        }

        return requestTokens(providerKey, provider, grant, false);
    }

    @Override
    public IntegrationTokens refresh(String providerKey, String refreshToken) {
        IntegrationProperties.Provider provider = properties.provider(providerKey);

        MultiValueMap<String, String> grant = new LinkedMultiValueMap<>();
        grant.add("grant_type", "refresh_token");
        grant.add("refresh_token", refreshToken);

        return requestTokens(providerKey, provider, grant, true);
    }

    /**
     * 제공자 쪽 인가를 지운다. 폐기 엔드포인트가 없는 제공자는 {@code revoke-url}을 비워 두므로 아무
     * 데도 부르지 않는다.
     *
     * <p>요청 형태가 제공자마다 다르다. Webex에는 RFC 7009 폐기 엔드포인트가 없어 Authorizations
     * API({@code DELETE})에 clientId를 실어 이 클라이언트에 대한 인가 자체를 지우고 — 문서상
     * {@code identity:tokens_read}·{@code identity:tokens_write}가 동의에 포함되어 있어야 한다 — Slack은
     * {@code GET auth.revoke}로 토큰 하나를 폐기한다(필요 스코프 없음). 두 경우 모두 토큰은
     * Authorization 헤더로 간다.
     *
     * <p>Discord는 RFC 7009 그대로다. 토큰을 헤더가 아니라 form 본문의 {@code token}에 싣고 client
     * id·secret을 같은 본문에 함께 보낸다. 헤더로 보내면 폐기할 토큰이 무엇인지 말하지 않은 요청이
     * 되어 조용히 아무것도 지워지지 않는다. 그래서 {@code revoke-token-parameter}가 채워진 제공자만
     * 본문으로 보낸다.
     *
     * <p>실패해도 예외를 올리지 않는다. 사용자가 끊겠다고 했는데 제공자가 응답하지 않는다는 이유로
     * 우리가 토큰을 계속 들고 있는 것이 더 나쁘다.
     */
    @Override
    public void revoke(String providerKey, String accessToken) {
        IntegrationProperties.Provider provider = properties.provider(providerKey);
        if (provider.revokeUrl() == null) {
            return;
        }
        IntegrationProperties.Dialect dialect = provider.dialect();

        UriComponentsBuilder uri = UriComponentsBuilder.fromUri(provider.revokeUrl());
        if (dialect.sendsClientIdOnRevoke()) {
            uri.queryParam(dialect.revokeClientIdParameter(), encoded(provider.clientId()));
        }

        try {
            RestClient.RequestBodySpec request = restClient
                    .method(dialect.revokeHttpMethod())
                    .uri(uri.build(true).toUri());
            if (dialect.sendsTokenInRevokeBody()) {
                MultiValueMap<String, String> form = credentials(provider);
                form.add(dialect.revokeTokenParameter(), accessToken);
                request.contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .body(form)
                        .retrieve()
                        .toBodilessEntity();
            } else {
                request.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .retrieve()
                        .toBodilessEntity();
            }
        } catch (RestClientResponseException e) {
            log.warn(
                    "{} authorization revocation answered {}; deleting the connection anyway",
                    providerKey,
                    e.getStatusCode().value());
        } catch (RestClientException e) {
            log.warn(
                    "{} authorization revocation failed; deleting the connection anyway: {}",
                    providerKey,
                    e.toString());
        }
    }

    private static MultiValueMap<String, String> credentials(IntegrationProperties.Provider provider) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("client_id", provider.clientId());
        form.add("client_secret", provider.clientSecret());
        return form;
    }

    /**
     * 토큰 요청. 대부분은 form 본문을 실은 POST이고 client id·secret도 같은 본문에 싣는다. 밴드는 GET에 파라미터를
     * 쿼리로, client는 {@code Authorization: Basic}으로 받는다({@link IntegrationProperties.Dialect}).
     *
     * <p>GET이면 코드·리프레시 토큰이 주소에 실린다. 연결 실패 예외는 주소를 메시지에 담으므로 원래 예외를 달지 않는다.
     */
    private IntegrationTokens requestTokens(
            String providerKey,
            IntegrationProperties.Provider provider,
            MultiValueMap<String, String> grant,
            boolean refreshing) {
        IntegrationProperties.Dialect dialect = provider.dialect();
        boolean basic = dialect.authenticatesClientWithBasic();
        MultiValueMap<String, String> parameters = new LinkedMultiValueMap<>();
        if (!basic) {
            parameters.addAll(credentials(provider));
        }
        parameters.addAll(grant);

        OAuthTokenResponse response;
        try {
            RestClient.RequestBodySpec request;
            if (dialect.requestsTokensWithGet()) {
                UriComponentsBuilder uri = UriComponentsBuilder.fromUri(provider.tokenUrl());
                parameters.forEach((name, values) -> values.forEach(value -> uri.queryParam(name, encoded(value))));
                request = restClient.method(HttpMethod.GET).uri(uri.build(true).toUri());
            } else {
                request = restClient
                        .post()
                        .uri(provider.tokenUrl())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .body(parameters);
            }
            if (basic) {
                request = request.headers(headers ->
                        headers.setBasicAuth(provider.clientId(), provider.clientSecret(), StandardCharsets.UTF_8));
            }
            response = request.accept(MediaType.APPLICATION_JSON).retrieve().body(OAuthTokenResponse.class);
        } catch (RestClientResponseException e) {
            throw failure(providerKey, refreshing, e);
        } catch (RestClientException e) {
            // 타임아웃·커넥션 실패. 리프레시 토큰이 죽었다는 근거가 아니므로 재동의로 내리지 않는다.
            if (dialect.requestsTokensWithGet()) {
                throw new IntegrationTokenExchangeFailedException(providerKey + " token endpoint could not be reached: "
                        + e.getClass().getSimpleName());
            }
            throw new IntegrationTokenExchangeFailedException(providerKey + " token endpoint could not be reached", e);
        }

        if (response == null) {
            throw new IntegrationTokenExchangeFailedException(providerKey + " token endpoint answered with no body");
        }
        // Slack은 실패도 HTTP 200으로 답하고 ok=false에만 싣는다. 상태 코드만 보면 실패가 성공으로 읽히고,
        // 뒤이어 "access_token 없음"이라는 엉뚱한 이유로 끝나 원인을 알 수 없게 된다.
        if (response.isFailure()) {
            throw rejected(providerKey, refreshing, response.error());
        }
        if (!response.isUsable()) {
            throw new IntegrationTokenExchangeFailedException(
                    providerKey + " token response had no usable access_token");
        }
        return response.toTokens();
    }

    /**
     * 4xx 본문이 죽은 리프레시 토큰을 말할 때만 재동의로 읽는다. 나머지 4xx는 설정 오류일 수 있고 5xx는
     * 제공자 사정이다 — 둘 다 연동을 재동의 상태로 내릴 근거가 되지 않는다.
     */
    private static RuntimeException failure(String providerKey, boolean refreshing, RestClientResponseException e) {
        HttpStatusCode status = e.getStatusCode();
        if (refreshing && status.is4xxClientError() && saysRefreshTokenIsDead(e.getResponseBodyAsString())) {
            return new IntegrationRefreshRejectedException(
                    providerKey + " rejected the refresh token with " + status.value());
        }
        log.warn("{} token endpoint answered {}", providerKey, status.value());
        return new IntegrationTokenExchangeFailedException(
                providerKey + " token endpoint answered " + status.value(), e);
    }

    /** 상태 코드 대신 {@code ok=false}로 실패를 말하는 제공자. 판정 기준은 4xx일 때와 같다. */
    private static RuntimeException rejected(String providerKey, boolean refreshing, String error) {
        if (refreshing && saysRefreshTokenIsDead(error)) {
            return new IntegrationRefreshRejectedException(providerKey + " rejected the refresh token: " + error);
        }
        log.warn("{} token endpoint answered ok=false with {}", providerKey, error);
        return new IntegrationTokenExchangeFailedException(
                providerKey + " token endpoint answered ok=false with " + error);
    }

    private static boolean saysRefreshTokenIsDead(String body) {
        return body != null && DEAD_REFRESH_TOKEN_ERRORS.stream().anyMatch(body::contains);
    }
}
