package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.ActiveProfiles;

import com.jaeychoi.omnime.infrastructure.integration.IntegrationProperties;

/**
 * 제공자 차이가 설정으로만 표현되므로, 그 설정이 실제로 바인딩되는지는 여기서만 알 수 있다. 단위
 * 테스트는 손으로 만든 {@code Provider}를 쓰기 때문에 yml의 오타를 잡지 못한다 — 그런 오타는 사용자가
 * 연동 버튼을 누르는 순간에야 드러난다.
 *
 * <p>스코프도 여기서 고정한다. 목록이 넓어지면 이미 연동한 사용자 전원이 다시 동의해야 하므로, 늘리는
 * 일은 조용히 지나가면 안 되는 변경이다.
 */
@SpringBootTest
@ActiveProfiles("test")
class IntegrationPropertiesBindingTest {

    @Autowired
    private IntegrationProperties properties;

    @Autowired
    private Environment environment;

    /**
     * Slack은 자격 증명이 채워지기 전까지 꺼져 있어야 한다. 켜져 있는데 값이 비면 카탈로그에는 멀쩡해
     * 보이고 사용자가 누르는 순간에 실패한다.
     */
    @Test
    void keepsSlackDisabledUntilItsCredentialsAreFilledIn() {
        assertThat(properties.oauth().get("slack").enabled()).isFalse();
    }

    /** Slack 방언. 하나라도 어긋나면 봇 토큰이 발급되거나 invalid_scope로 거절당한다. */
    @Test
    void bindsTheSlackDialectFromTheConfigurationFile() {
        IntegrationProperties.Dialect dialect = properties.oauth().get("slack").dialect();

        assertThat(dialect.scopeParameter()).isEqualTo("user_scope");
        assertThat(dialect.scopeSeparator()).isEqualTo(",");
        assertThat(dialect.accountHttpMethod()).isEqualTo(HttpMethod.POST);
        assertThat(dialect.revokeHttpMethod()).isEqualTo(HttpMethod.GET);
        assertThat(dialect.sendsResponseType())
                .as("Slack authorize 문서에 없는 파라미터는 보내지 않는다")
                .isFalse();
        assertThat(dialect.sendsClientIdOnRevoke())
                .as("auth.revoke는 clientId를 받지 않는다")
                .isFalse();
    }

    /** Discord도 자격 증명이 채워지기 전까지 꺼져 있어야 한다. 이유는 Slack과 같다. */
    @Test
    void keepsDiscordDisabledUntilItsCredentialsAreFilledIn() {
        assertThat(properties.oauth().get("discord").enabled()).isFalse();
    }

    /**
     * Discord 방언. authorize는 기본값 그대로(scope, 공백)이고 다른 것은 폐기의 모양이다. 폐기가 헤더로
     * 나가면 아무것도 지워지지 않는다.
     */
    @Test
    void bindsTheDiscordDialectFromTheConfigurationFile() {
        IntegrationProperties.Dialect dialect =
                properties.oauth().get("discord").dialect();

        assertThat(dialect.responseType()).isEqualTo("code");
        assertThat(dialect.scopeParameter()).isEqualTo("scope");
        assertThat(dialect.scopeSeparator()).isEqualTo(" ");
        assertThat(dialect.accountHttpMethod()).isEqualTo(HttpMethod.GET);
        assertThat(dialect.revokeHttpMethod()).isEqualTo(HttpMethod.POST);
        assertThat(dialect.sendsTokenInRevokeBody())
                .as("RFC 7009은 폐기할 토큰을 본문 token으로 받는다")
                .isTrue();
        assertThat(dialect.sendsClientIdOnRevoke())
                .as("client id는 쿼리가 아니라 form 본문으로 간다")
                .isFalse();
    }

    /**
     * Discord에서 메시지를 받는 경로는 Gateway뿐이고 거기에는 봇만 붙는다. 메시지를 읽을 수 있는 user
     * 스코프가 문서의 스코프 표에 하나도 없으므로 {@code bot}은 선택이 아니다. {@code email}은 계정
     * 특정에 필요 없고 {@code applications.commands}는 문서상 {@code bot}에 기본 포함이라 적지 않는다.
     *
     * <p>지금 넓히는 이유는 카탈로그의 discord 행이 available=false라 연동한 사용자가 0명이기 때문이다.
     * 나중에 넓히면 이미 연동한 사용자 전원이 다시 동의해야 한다.
     */
    @Test
    void asksDiscordForTheBotScopeThatMakesMessageReceptionPossibleAtAll() {
        assertThat(String.join(" ", properties.oauth().get("discord").scopes())).isEqualTo("identify guilds bot");
    }

    /**
     * 봇에게 줄 권한. VIEW_CHANNEL(1 &lt;&lt; 10 = 1024)이 채널을 보고 그 안의 메시지를 읽게 하고,
     * READ_MESSAGE_HISTORY(1 &lt;&lt; 16 = 65536)가 지난 메시지를 읽게 한다. 합이 66560이다. 넓히면
     * 동의 화면이 무서워지고, 나중에 넓히면 사용자가 설치를 다시 해야 하므로 이 값은 조용히 바뀌면
     * 안 되는 값이다.
     */
    @Test
    void asksDiscordForTheTwoPermissionsThatReadingMessagesActuallyNeeds() {
        assertThat(properties.oauth().get("discord").authorizeParameters())
                .containsExactly(entry("permissions", "66560"));
    }

    /**
     * Discord 연동 하나는 봇이 들어간 서버(길드) 하나이고 방은 그 안의 채널이다. {@code {roomId}} 자리에는
     * 연동 행의 길드 id가 들어간다 — 채널 목록은 사용자 토큰으로 열리지 않으므로 주소가 설정에 있어야 한다.
     */
    @Test
    void bindsTheDiscordChannelEndpointThatTurnsAGuildIntoRooms() {
        IntegrationProperties.Provider discord = properties.oauth().get("discord");

        assertThat(discord.channelsUrl()).isEqualTo("https://discord.com/api/v10/guilds/{roomId}/channels");
        assertThat(discord.listsRoomsInsideTheInstallation()).isTrue();
        assertThat(discord.roomsUrl()).as("연동이 곧 길드이므로 사용자가 속한 길드 목록은 묻지 않는다").isNull();
    }

    /**
     * 웹훅을 걸고 본문을 되찾는 두 주소. 앞의 것이 없으면 등록할 곳이 없고, 뒤의 것이 없으면 Webex가
     * id만 보내 오는 이벤트에서 본문을 영영 얻지 못한다.
     */
    @Test
    void bindsTheWebexWebhookAndMessageEndpoints() {
        IntegrationProperties.Provider webex = properties.oauth().get("webex");

        assertThat(webex.webhooksUrl()).hasToString("https://webexapis.com/v1/webhooks");
        assertThat(webex.messageUrl()).isEqualTo("https://webexapis.com/v1/messages/{messageId}");
    }

    /**
     * 제공자에게 알려 줄 우리 주소. 수신 경로는 제공자마다 같은 한 벌이라 공개 주소 하나에서 만들어진다 —
     * 제공자마다 전체 주소를 적어 두면 호스트가 바뀌는 날 하나가 옛 주소로 남는다.
     */
    @Test
    void buildsTheInboundEventUrlFromOnePublicAddress() {
        assertThat(properties.eventsUrl("webex"))
                .hasToString(properties.publicBaseUrl() + "/v1/integrations/webex/events");
    }

    /**
     * 제공자에게 "여기로 돌려보내라"고 알려 줄 콜백 주소. 이것도 공개 주소 하나에서 나온다 — 넷이 같은
     * 호스트를 각자 들고 있으면 도메인을 옮기는 날 하나가 옛 주소로 남고, authorize와 토큰 교환에 서로
     * 다른 값이 실려 제공자가 redirect_uri_mismatch로 거절한다.
     *
     * <p>yml의 중첩 플레이스홀더({@code ${A:${B}/x}})는 눈으로 확인되지 않는다. 되는 것처럼 보이고
     * 안 되면 사용자가 연동 버튼을 누르는 순간에야 드러나므로 여기서 고정한다.
     */
    @Test
    void buildsEveryRedirectUriFromTheOnePublicAddress() {
        for (String key : List.of("webex", "slack", "discord", "naver-band")) {
            assertThat(properties.oauth().get(key).redirectUri())
                    .as(key)
                    .hasToString(properties.publicBaseUrl() + "/v1/integrations/" + key + "/callback");
        }
    }

    /**
     * 밴드는 자격 증명이 채워지기 전까지 꺼져 있다. yml은 키를 {@code "[naver-band]"}로 적어 Spring이 map 키를 손대지
     * 않게 한다 — 키가 제공자 키와 어긋나면 이 블록을 아무도 찾지 못한다.
     */
    @Test
    void bindsTheNaverBandBlockUnderItsProviderKeyAndKeepsItOff() {
        assertThat(properties.oauth()).containsKey("naver-band");
        assertThat(properties.oauth().get("naver-band").enabled()).isFalse();
    }

    /**
     * 밴드 문서의 모양: authorize는 스코프 없이(콘솔에서 정한다) response_type=code, 토큰은 GET + Basic, API는 access_token을
     * 쿼리로. yml의 오타는 기본값(POST·form·헤더)으로 되돌아가 조용히 지나가므로 여기서 고정한다.
     */
    @Test
    void bindsTheNaverBandDialectFromTheConfigurationFile() {
        IntegrationProperties.Provider band = properties.oauth().get("naver-band");
        IntegrationProperties.Dialect dialect = band.dialect();

        assertThat(band.scopes()).as("스코프는 콘솔에서 정한다").isNullOrEmpty();
        assertThat(dialect.responseType()).isEqualTo("code");
        assertThat(dialect.requestsTokensWithGet()).isTrue();
        assertThat(dialect.authenticatesClientWithBasic()).isTrue();
        assertThat(dialect.accessTokenParameter()).isEqualTo("access_token");
        assertThat(band.revokeUrl()).as("폐기 엔드포인트는 문서에 없다").isNull();
    }

    /** 밴드를 위해 더한 세 손잡이는 적지 않은 제공자에게 지금 동작 그대로여야 한다 — POST, form 인증, Bearer 헤더. */
    @Test
    void keepsTheExistingProvidersOnPostFormCredentialsAndBearerHeaders() {
        for (String key : List.of("webex", "slack", "discord")) {
            IntegrationProperties.Dialect dialect = properties.oauth().get(key).dialect();
            assertThat(dialect.requestsTokensWithGet()).as(key).isFalse();
            assertThat(dialect.authenticatesClientWithBasic()).as(key).isFalse();
            assertThat(dialect.sendsAccessTokenInQuery()).as(key).isFalse();
        }
    }

    /** 웹훅으로 메시지를 받지 않는 제공자에게는 두 주소가 없어야 한다. 있으면 엉뚱한 곳에 등록이 간다. */
    @Test
    void leavesTheWebhookEndpointsEmptyForProvidersThatDoNotUseThem() {
        assertThat(properties.oauth().get("discord").webhooksUrl()).isNull();
        assertThat(properties.oauth().get("discord").messageUrl()).isNull();
        assertThat(properties.oauth().get("slack").webhooksUrl())
                .as("Slack은 앱 단위로 구독하므로 우리가 걸 웹훅이 없다")
                .isNull();
    }

    /** 추가 authorize 파라미터를 적지 않은 제공자는 비어 있어야 한다. 기존 URL이 바뀌면 안 된다. */
    @Test
    void keepsTheOtherProvidersWithoutExtraAuthorizeParametersOrAChannelEndpoint() {
        assertThat(properties.oauth().get("webex").authorizeParameters()).isEmpty();
        assertThat(properties.oauth().get("slack").authorizeParameters()).isEmpty();
        assertThat(properties.oauth().get("webex").listsRoomsInsideTheInstallation())
                .isFalse();
        assertThat(properties.oauth().get("slack").listsRoomsInsideTheInstallation())
                .isFalse();
    }

    /**
     * Discord 메시지 수신은 Gateway(WebSocket)뿐이라 이 블록이 켜져 있어야 아무거나 들어온다. 기본값이
     * 켜짐인 것은 이것이 켜는 스위치가 아니라 개발 중에 끄는 스위치이기 때문이고, 실제로 접속을 여는
     * 조건은 {@code integration.oauth.discord.enabled}와 봇 토큰이라 여기가 켜져 있어도 자격 증명이
     * 없으면 아무 일도 일어나지 않는다.
     *
     * <p>주소에 버전과 인코딩이 박혀 있지 않으면 Discord가 기본 버전을 올리는 날 프레임 모양이 조용히
     * 바뀐다. yml의 오타는 기본값으로 되돌아가 조용히 지나가므로 여기서 고정한다.
     */
    @Test
    void bindsTheDiscordGatewayBlockThatIsTheOnlyWayMessagesArriveAtAll() {
        assertThat(environment.getProperty("integration.discord.gateway.enabled", Boolean.class))
                .isTrue();
        assertThat(environment.getProperty("integration.discord.gateway.url"))
                .isEqualTo("wss://gateway.discord.gg/?v=10&encoding=json");
    }

    /** Slack 블록을 더하면서 Webex가 쓰던 형태가 바뀌면 안 된다. */
    @Test
    void keepsTheWebexDialectUnchanged() {
        IntegrationProperties.Dialect dialect = properties.oauth().get("webex").dialect();

        assertThat(dialect.responseType()).isEqualTo("code");
        assertThat(dialect.scopeParameter()).isEqualTo("scope");
        assertThat(dialect.scopeSeparator()).isEqualTo(" ");
        assertThat(dialect.accountHttpMethod()).isEqualTo(HttpMethod.GET);
        assertThat(dialect.revokeHttpMethod()).isEqualTo(HttpMethod.DELETE);
        assertThat(dialect.revokeClientIdParameter()).isEqualTo("clientId");
    }
}
