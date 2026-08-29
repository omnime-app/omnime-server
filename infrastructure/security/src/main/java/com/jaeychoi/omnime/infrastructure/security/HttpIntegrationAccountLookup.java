package com.jaeychoi.omnime.infrastructure.security;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.jaeychoi.omnime.domain.integration.IntegrationAccountLookup;
import com.jaeychoi.omnime.domain.integration.IntegrationIdentity;
import com.jaeychoi.omnime.domain.integration.IntegrationTokenExchangeFailedException;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 발급받은 액세스 토큰으로 제공자의 "내 정보" API를 불러 연동 계정을 확인한다.
 *
 * <p>토큰은 로그에 남기지 않는다. 남는 것은 제공자 키와 상태 코드뿐이다.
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

        IntegrationAccountResponse response;
        try {
            response = restClient
                    .get()
                    .uri(provider.accountUrl())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(IntegrationAccountResponse.class);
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
            throw new IntegrationTokenExchangeFailedException(
                    providerKey + " account endpoint could not be reached", e);
        }

        if (response == null || !response.isUsable()) {
            throw new IntegrationTokenExchangeFailedException(providerKey + " account response carried no account id");
        }
        return new IntegrationIdentity(response.subject(), response.primaryEmail());
    }
}
