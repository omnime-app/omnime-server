package com.jaeychoi.omnime.infrastructure.integration;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * 연동 테스트가 쓰는 설정 대역. 제공자 블록을 손으로 조립하면 방언 항목이 늘 때마다 테스트가 함께
 * 흔들리므로, 제공자들의 실제 형태를 여기 한 곳에 둔다.
 */
public final class IntegrationPropertiesFixture {

    static final String WEBEX_AUTHORIZE_URL = "https://webexapis.com/v1/authorize";
    static final String WEBEX_TOKEN_URL = "https://webexapis.com/v1/access_token";
    static final String WEBEX_REVOKE_URL = "https://webexapis.com/v1/authorizations";
    static final String WEBEX_ACCOUNT_URL = "https://webexapis.com/v1/people/me";
    static final String WEBEX_ROOMS_URL = "https://webexapis.com/v1/rooms?max=1000";
    public static final String WEBEX_WEBHOOKS_URL = "https://webexapis.com/v1/webhooks";
    static final String WEBEX_MESSAGE_URL = "https://webexapis.com/v1/messages/{messageId}";
    static final String PUBLIC_BASE_URL = "https://api.example.com";
    public static final String WEBEX_EVENTS_URL = PUBLIC_BASE_URL + "/v1/integrations/webex/events";

    static final String SLACK_AUTHORIZE_URL = "https://slack.com/oauth/v2/authorize";
    static final String SLACK_TOKEN_URL = "https://slack.com/api/oauth.v2.access";
    static final String SLACK_REVOKE_URL = "https://slack.com/api/auth.revoke";
    static final String SLACK_ACCOUNT_URL = "https://slack.com/api/auth.test";
    static final String SLACK_ROOMS_URL =
            "https://slack.com/api/users.conversations?types=public_channel,private_channel,mpim&exclude_archived=true&limit=1000";

    static final String DISCORD_AUTHORIZE_URL = "https://discord.com/oauth2/authorize";
    static final String DISCORD_TOKEN_URL = "https://discord.com/api/v10/oauth2/token";
    static final String DISCORD_REVOKE_URL = "https://discord.com/api/v10/oauth2/token/revoke";
    static final String DISCORD_ACCOUNT_URL = "https://discord.com/api/v10/users/@me";
    static final String DISCORD_CHANNELS_URL = "https://discord.com/api/v10/guilds/{roomId}/channels";
    static final String DISCORD_BOT_TOKEN = "discord-bot-token-1";

    static final String BAND_AUTHORIZE_URL = "https://auth.band.us/oauth2/authorize";
    static final String BAND_TOKEN_URL = "https://auth.band.us/oauth2/token";
    static final String BAND_ACCOUNT_URL = "https://openapi.band.us/v2/profile";
    static final String BAND_ROOMS_URL = "https://openapi.band.us/v2.1/bands";

    private IntegrationPropertiesFixture() {}

    /** 폐기 엔드포인트는 비어 있다. 운영 설정과 같은 상태다. */
    public static IntegrationProperties.Provider webex() {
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
                null,
                URI.create(WEBEX_WEBHOOKS_URL),
                WEBEX_MESSAGE_URL,
                List.of("spark:people_read", "spark:messages_read"),
                null,
                null,
                null,
                new IntegrationProperties.Dialect("code", null, null, null, null, "clientId", null, null, null, null));
    }

    /** 방 목록 주소는 비어 있다. 그것을 채운 형태가 필요한 테스트는 {@link #slackListingRoomsAt}를 쓴다. */
    public static IntegrationProperties.Provider slack() {
        return slackListingRoomsAt(null);
    }

    static IntegrationProperties.Provider slackListingRoomsAt(URI roomsUrl) {
        return new IntegrationProperties.Provider(
                true,
                "slack-client-1",
                "slack-secret-1",
                URI.create("https://api.example.com/v1/integrations/slack/callback"),
                URI.create(SLACK_AUTHORIZE_URL),
                URI.create(SLACK_TOKEN_URL),
                URI.create(SLACK_REVOKE_URL),
                URI.create(SLACK_ACCOUNT_URL),
                roomsUrl,
                null,
                null,
                null,
                List.of("channels:read", "channels:history"),
                null,
                "signing-secret-1",
                null,
                new IntegrationProperties.Dialect(
                        null, "user_scope", ",", "POST", "GET", null, null, null, null, null));
    }

    /**
     * 꺼져 있는 Slack. <b>배포 기본값이 이 상태다</b>({@code SLACK_ENABLED=false}) — 수신 경로가 켜지지
     * 않은 서버에서 어떻게 답하는지가 이 대역으로 확인된다.
     */
    public static IntegrationProperties.Provider slackDisabled() {
        IntegrationProperties.Provider slack = slack();
        return copyOfSlack(false, slack.clientId(), slack.clientSecret(), slack.redirectUri(), slack.signingSecret());
    }

    /** OAuth 자격 증명만 비어 있다. 웹훅을 받는 데에는 쓰이지 않는 값들이다. */
    public static IntegrationProperties.Provider slackWithoutOAuthCredentials() {
        return copyOfSlack(true, null, null, null, slack().signingSecret());
    }

    /** 서명에 쓸 비밀값이 없다. 수신 경로에 신원을 세울 근거가 하나도 없는 상태다. */
    public static IntegrationProperties.Provider slackWithoutSigningSecret() {
        IntegrationProperties.Provider slack = slack();
        return copyOfSlack(true, slack.clientId(), slack.clientSecret(), slack.redirectUri(), null);
    }

    private static IntegrationProperties.Provider copyOfSlack(
            boolean enabled, String clientId, String clientSecret, URI redirectUri, String signingSecret) {
        IntegrationProperties.Provider slack = slack();
        return new IntegrationProperties.Provider(
                enabled,
                clientId,
                clientSecret,
                redirectUri,
                slack.authorizeUrl(),
                slack.tokenUrl(),
                slack.revokeUrl(),
                slack.accountUrl(),
                slack.roomsUrl(),
                slack.channelsUrl(),
                slack.webhooksUrl(),
                slack.messageUrl(),
                slack.scopes(),
                slack.authorizeParameters(),
                signingSecret,
                slack.botToken(),
                slack.dialect());
    }

    /** 연동 하나가 길드 하나다. 방 = 그 길드의 채널이고 목록은 봇 토큰으로 한 번에 얻는다. */
    static IntegrationProperties.Provider discord() {
        return new IntegrationProperties.Provider(
                true,
                "discord-client-1",
                "discord-secret-1",
                URI.create("https://api.example.com/v1/integrations/discord/callback"),
                URI.create(DISCORD_AUTHORIZE_URL),
                URI.create(DISCORD_TOKEN_URL),
                URI.create(DISCORD_REVOKE_URL),
                URI.create(DISCORD_ACCOUNT_URL),
                null,
                DISCORD_CHANNELS_URL,
                null,
                null,
                List.of("identify", "guilds", "bot"),
                Map.of("permissions", "66560"),
                null,
                DISCORD_BOT_TOKEN,
                new IntegrationProperties.Dialect("code", null, null, null, "POST", null, "token", null, null, null));
    }

    /**
     * 연동 하나가 사람 하나다. 스코프는 밴드 콘솔에서 정하므로 비어 있고, 토큰은 GET + Basic, API 토큰은 쿼리
     * {@code access_token}으로 간다. 폐기 엔드포인트는 문서에 없다.
     */
    static IntegrationProperties.Provider naverBand() {
        return new IntegrationProperties.Provider(
                true,
                "band-client-1",
                "band-secret-1",
                URI.create("https://api.example.com/v1/integrations/naver-band/callback"),
                URI.create(BAND_AUTHORIZE_URL),
                URI.create(BAND_TOKEN_URL),
                null,
                URI.create(BAND_ACCOUNT_URL),
                URI.create(BAND_ROOMS_URL),
                null,
                null,
                null,
                List.of(),
                null,
                null,
                null,
                new IntegrationProperties.Dialect(
                        "code", null, null, null, null, null, null, "GET", "basic", "access_token"));
    }

    public static IntegrationProperties properties(String key, IntegrationProperties.Provider provider) {
        return new IntegrationProperties(
                URI.create(PUBLIC_BASE_URL), Duration.ofMinutes(10), Duration.ofMinutes(5), Map.of(key, provider));
    }

    /** 공개 주소를 설정하지 않은 서버. 웹훅을 걸려는 순간 무엇이 비었는지 말해 주는지 확인할 때 쓴다. */
    public static IntegrationProperties withoutPublicBaseUrl(String key, IntegrationProperties.Provider provider) {
        return new IntegrationProperties(null, Duration.ofMinutes(10), Duration.ofMinutes(5), Map.of(key, provider));
    }

    public static IntegrationProperties allProviders() {
        return new IntegrationProperties(
                URI.create(PUBLIC_BASE_URL),
                Duration.ofMinutes(10),
                Duration.ofMinutes(5),
                Map.of("webex", webex(), "slack", slack(), "discord", discord(), "naver-band", naverBand()));
    }
}
