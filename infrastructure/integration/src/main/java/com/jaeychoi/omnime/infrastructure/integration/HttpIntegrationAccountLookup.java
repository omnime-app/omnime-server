package com.jaeychoi.omnime.infrastructure.integration;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationAccountLookup;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationIdentity;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationTokenExchangeFailedException;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 발급받은 액세스 토큰으로 제공자의 "내 정보" API를 불러 연동 계정을 확인한다.
 *
 * <p>HTTP 메서드를 설정에서 받는다. Webex의 {@code /people/me}는 REST 자원이라 GET이지만 Slack의
 * {@code auth.test}는 Web API 메서드라 문서가 POST로 규정한다.
 *
 * <p>토큰은 로그에 남기지 않는다. 남는 것은 제공자 키와 상태 코드, 그리고 제공자가 준 오류 코드뿐이다.
 */
@Slf4j
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class HttpIntegrationAccountLookup implements IntegrationAccountLookup {

    private final RestClient restClient;
    private final IntegrationProperties properties;

    @Override
    public IntegrationIdentity lookup(String providerKey, String accessToken) {
        IntegrationProperties.Provider provider = properties.provider(providerKey);
        if (provider.accountUrl() == null) {
            throw new IllegalStateException("integration.oauth." + providerKey + " has no account-url");
        }

        HttpMethod method = provider.dialect().accountHttpMethod();
        IntegrationAccountResponse response;
        try {
            RestClient.RequestBodySpec request =
                    authorized(restClient.method(method), provider, accessToken).accept(MediaType.APPLICATION_JSON);
            if (method != HttpMethod.GET) {
                // 인자는 Authorization 헤더로만 보내므로 본문은 비어 있다. 그래도 형식은 밝힌다 —
                // Slack Web API는 form 요청을 기대하고, 타입이 없으면 무엇으로 읽을지 알 수 없다.
                request = request.contentType(MediaType.APPLICATION_FORM_URLENCODED);
            }
            response = request.retrieve().body(IntegrationAccountResponse.class);
        } catch (RestClientResponseException e) {
            log.warn(
                    "{} account endpoint answered {}",
                    providerKey,
                    e.getStatusCode().value());
            throw new IntegrationTokenExchangeFailedException(
                    providerKey + " account endpoint answered "
                            + e.getStatusCode().value(),
                    e);
        } catch (RestClientException e) {
            if (provider.dialect().sendsAccessTokenInQuery()) {
                // 주소에 토큰이 있다. 원래 예외를 달면 그 메시지로 토큰이 로그에 찍힌다.
                throw new IntegrationTokenExchangeFailedException(providerKey
                        + " account endpoint could not be reached: " + IntegrationTokenInQuery.redact(e.getMessage()));
            }
            throw new IntegrationTokenExchangeFailedException(
                    providerKey + " account endpoint could not be reached", e);
        }

        if (response == null) {
            throw new IntegrationTokenExchangeFailedException(providerKey + " account endpoint answered with no body");
        }
        // 스코프가 모자라거나 토큰이 죽었을 때 Slack은 200에 ok=false로 답한다. 이걸 성공으로 읽으면
        // 계정 id가 없다는 엉뚱한 이유로 끝나 원인을 알 수 없다.
        if (response.isFailure()) {
            log.warn("{} account endpoint answered ok=false with {}", providerKey, response.error());
            throw new IntegrationTokenExchangeFailedException(
                    providerKey + " account endpoint answered ok=false with " + response.error());
        }
        if (!response.isUsable()) {
            throw new IntegrationTokenExchangeFailedException(providerKey + " account response carried no account id");
        }
        return new IntegrationIdentity(response.subject(), response.primaryEmail(), response.label());
    }

    /** 토큰을 헤더로 받는 제공자는 Bearer로, 쿼리로 받는 제공자(밴드)는 주소 뒤에 붙인다. */
    private static RestClient.RequestBodySpec authorized(
            RestClient.RequestBodyUriSpec spec, IntegrationProperties.Provider provider, String accessToken) {
        IntegrationProperties.Dialect dialect = provider.dialect();
        if (dialect.sendsAccessTokenInQuery()) {
            return spec.uri(IntegrationTokenInQuery.withToken(
                    provider.accountUrl(), dialect.accessTokenParameter(), accessToken));
        }
        return spec.uri(provider.accountUrl()).header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
    }
}
