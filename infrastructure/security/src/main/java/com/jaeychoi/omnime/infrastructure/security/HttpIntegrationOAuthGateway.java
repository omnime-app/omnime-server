package com.jaeychoi.omnime.infrastructure.security;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

import com.jaeychoi.omnime.domain.integration.IntegrationOAuthGateway;
import com.jaeychoi.omnime.domain.integration.IntegrationRefreshRejectedException;
import com.jaeychoi.omnime.domain.integration.IntegrationTokenExchangeFailedException;
import com.jaeychoi.omnime.domain.integration.IntegrationTokens;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 표준 authorization code 흐름을 설정대로 수행한다. 제공자마다 클래스를 만들지 않는 이유는
 * 차이가 엔드포인트와 스코프뿐이기 때문이다.
 *
 * <p>client secret은 이 모듈 안에서만 존재한다. 앱은 authorize URL만 받고 토큰 교환은 서버가 한다.
 *
 * <p>토큰·코드·검증자는 로그에 남기지 않는다. 남는 것은 제공자 키와 상태 코드뿐이다.
 */
@Slf4j
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class HttpIntegrationOAuthGateway implements IntegrationOAuthGateway {

    private static final String INVALID_GRANT = "invalid_grant";

    private final RestClient restClient;
    private final IntegrationProperties properties;

    /**
     * 값은 직접 퍼센트 인코딩한다. {@code UriComponentsBuilder.encode()}는 query 값의 {@code :}와
     * {@code /}를 예약문자로 보지 않아 그대로 남기는데, Webex 문서는 URL 인코딩된 파라미터를 요구한다.
     */
    @Override
    public URI authorizeUrl(String providerKey, String state) {
        IntegrationProperties.Provider provider = properties.provider(providerKey);
        UriComponentsBuilder builder = UriComponentsBuilder.fromUri(provider.authorizeUrl())
                .queryParam("response_type", "code")
                .queryParam("client_id", encoded(provider.clientId()))
                .queryParam("redirect_uri", encoded(provider.redirectUri().toString()))
                .queryParam("scope", encoded(String.join(" ", provider.scopes())))
                .queryParam("state", encoded(state));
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

        MultiValueMap<String, String> form = credentials(provider);
        form.add("grant_type", "authorization_code");
        form.add("code", code);
        form.add("redirect_uri", provider.redirectUri().toString());

        return post(providerKey, provider.tokenUrl(), form, false);
    }

    @Override
    public IntegrationTokens refresh(String providerKey, String refreshToken) {
        IntegrationProperties.Provider provider = properties.provider(providerKey);

        MultiValueMap<String, String> form = credentials(provider);
        form.add("grant_type", "refresh_token");
        form.add("refresh_token", refreshToken);

        return post(providerKey, provider.tokenUrl(), form, true);
    }

    /**
     * Webex에는 RFC 7009 폐기 엔드포인트가 없다. 대신 Authorizations API로 이 clientId에 대한 사용자의
     * 인가 자체를 지운다 — 문서상 {@code identity:tokens_read}·{@code identity:tokens_write} 스코프가
     * 동의에 포함되어 있어야 한다.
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

        try {
            restClient
                    .delete()
                    .uri(UriComponentsBuilder.fromUri(provider.revokeUrl())
                            .queryParam("clientId", encoded(provider.clientId()))
                            .build(true)
                            .toUri())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .retrieve()
                    .toBodilessEntity();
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

    private IntegrationTokens post(
            String providerKey, URI tokenUrl, MultiValueMap<String, String> form, boolean refreshing) {
        OAuthTokenResponse response;
        try {
            response = restClient
                    .post()
                    .uri(tokenUrl)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(form)
                    .retrieve()
                    .body(OAuthTokenResponse.class);
        } catch (RestClientResponseException e) {
            throw failure(providerKey, refreshing, e);
        } catch (RestClientException e) {
            // 타임아웃·커넥션 실패. 리프레시 토큰이 죽었다는 근거가 아니므로 재동의로 내리지 않는다.
            throw new IntegrationTokenExchangeFailedException(providerKey + " token endpoint could not be reached", e);
        }

        if (response == null || !response.isUsable()) {
            throw new IntegrationTokenExchangeFailedException(
                    providerKey + " token response had no usable access_token");
        }
        return response.toTokens();
    }

    /**
     * {@code invalid_grant}만 "이 리프레시 토큰은 끝났다"는 뜻이다. 나머지 4xx는 설정 오류일 수 있고
     * 5xx는 제공자 사정이다 — 둘 다 연동을 재동의 상태로 내릴 근거가 되지 않는다.
     */
    private static RuntimeException failure(String providerKey, boolean refreshing, RestClientResponseException e) {
        HttpStatusCode status = e.getStatusCode();
        if (refreshing
                && status.is4xxClientError()
                && e.getResponseBodyAsString().contains(INVALID_GRANT)) {
            return new IntegrationRefreshRejectedException(
                    providerKey + " rejected the refresh token with " + status.value());
        }
        log.warn("{} token endpoint answered {}", providerKey, status.value());
        return new IntegrationTokenExchangeFailedException(
                providerKey + " token endpoint answered " + status.value(), e);
    }
}
