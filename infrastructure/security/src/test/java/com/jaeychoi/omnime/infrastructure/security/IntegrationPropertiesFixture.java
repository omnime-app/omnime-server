package com.jaeychoi.omnime.infrastructure.security;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * 연동 테스트가 쓰는 설정 대역. 제공자 블록을 손으로 조립하면 방언 항목이 늘 때마다 테스트가 함께
 * 흔들리므로, 두 제공자의 실제 형태를 여기 한 곳에 둔다.
 */
final class IntegrationPropertiesFixture {

    static final String WEBEX_AUTHORIZE_URL = "https://webexapis.com/v1/authorize";
    static final String WEBEX_TOKEN_URL = "https://webexapis.com/v1/access_token";
    static final String WEBEX_REVOKE_URL = "https://webexapis.com/v1/authorizations";
    static final String WEBEX_ACCOUNT_URL = "https://webexapis.com/v1/people/me";
    static final String WEBEX_ROOMS_URL = "https://webexapis.com/v1/rooms?max=1000";

    static final String SLACK_AUTHORIZE_URL = "https://slack.com/oauth/v2/authorize";
    static final String SLACK_TOKEN_URL = "https://slack.com/api/oauth.v2.access";
    static final String SLACK_REVOKE_URL = "https://slack.com/api/auth.revoke";
    static final String SLACK_ACCOUNT_URL = "https://slack.com/api/auth.test";

    private IntegrationPropertiesFixture() {}

    /** 폐기 엔드포인트는 비어 있다. 운영 설정과 같은 상태다. */
    static IntegrationProperties.Provider webex() {
        return webexRevocableAt(null);
    }

    static IntegrationProperties.Provider webexRevocableAt(URI revokeUrl) {
        return new IntegrationProperties.Provider(
                true,
                "client-1",
                "secret-1",
                URI.create("omnime://integration-callback"),
                URI.create(WEBEX_AUTHORIZE_URL),
                URI.create(WEBEX_TOKEN_URL),
                revokeUrl,
                URI.create(WEBEX_ACCOUNT_URL),
                URI.create(WEBEX_ROOMS_URL),
                List.of("spark:people_read", "spark:messages_read"),
                null,
                new IntegrationProperties.Dialect("code", null, null, null, null, "clientId"));
    }

    static IntegrationProperties.Provider slack() {
        return new IntegrationProperties.Provider(
                true,
                "slack-client-1",
                "slack-secret-1",
                URI.create("https://api.example.com/v1/integrations/slack/callback"),
                URI.create(SLACK_AUTHORIZE_URL),
                URI.create(SLACK_TOKEN_URL),
                URI.create(SLACK_REVOKE_URL),
                URI.create(SLACK_ACCOUNT_URL),
                null,
                List.of("channels:read", "channels:history"),
                "signing-secret-1",
                new IntegrationProperties.Dialect(null, "user_scope", ",", "POST", "GET", null));
    }

    static IntegrationProperties properties(String key, IntegrationProperties.Provider provider) {
        return new IntegrationProperties(null, Duration.ofMinutes(10), Duration.ofMinutes(5), Map.of(key, provider));
    }

    static IntegrationProperties bothProviders() {
        return new IntegrationProperties(
                null, Duration.ofMinutes(10), Duration.ofMinutes(5), Map.of("webex", webex(), "slack", slack()));
    }
}
