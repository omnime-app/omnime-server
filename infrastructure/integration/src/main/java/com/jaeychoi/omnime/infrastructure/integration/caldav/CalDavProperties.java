package com.jaeychoi.omnime.infrastructure.integration.caldav;

import java.net.URI;
import java.time.ZoneId;
import java.util.Map;
import java.util.Optional;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * CalDAV로 읽는 제공자들. 키는 {@code integration_providers.provider_key}다.
 *
 * <p>{@code baseUrl}은 계정 탐색을 시작하는 주소다({@code current-user-principal}을 묻는 곳).
 * {@code defaultTimezone}은 시간대 없이 적힌(떠 있는) 시각을 읽을 시간대다 — 네이버는 한국 서비스라
 * {@code Asia/Seoul}이다.
 */
@ConfigurationProperties(prefix = "integration.caldav")
record CalDavProperties(Map<String, Server> providers) {

    CalDavProperties {
        providers = providers == null ? Map.of() : Map.copyOf(providers);
    }

    Optional<Server> server(String providerKey) {
        return Optional.ofNullable(providers.get(providerKey));
    }

    record Server(URI baseUrl, ZoneId defaultTimezone) {

        Server {
            defaultTimezone = defaultTimezone == null ? ZoneId.of("Asia/Seoul") : defaultTimezone;
        }
    }
}
