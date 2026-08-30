package com.jaeychoi.omnime.domain.integration.authorization;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationOAuthGateway;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProvider;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderNotAvailableException;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderNotFoundException;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderRepository;

import lombok.RequiredArgsConstructor;

/**
 * 인가 흐름을 연다. {@code state}는 서버가 만들어 사용자에게 묶어 저장하고, 앱에는 조립된 authorize
 * URL과 {@code state}만 준다.
 */
@RequiredArgsConstructor
public class StartIntegrationAuthorization {

    private final IntegrationProviderRepository providers;
    private final AuthorizationRequestStore authorizationRequests;
    private final AuthorizationStateGenerator states;
    private final IntegrationOAuthGateway oauth;
    private final Duration stateTtl;
    private final Clock clock;

    public StartedAuthorization start(UUID userId, String providerKey) {
        IntegrationProvider provider = providers
                .findByKey(providerKey)
                .orElseThrow(() -> new IntegrationProviderNotFoundException(providerKey));
        if (!provider.available()) {
            throw new IntegrationProviderNotAvailableException(provider.key());
        }

        String state = states.generate();
        authorizationRequests.save(new AuthorizationRequest(
                state, userId, provider.key(), clock.instant().plus(stateTtl)));

        return new StartedAuthorization(oauth.authorizeUrl(provider.key(), state), state);
    }
}
