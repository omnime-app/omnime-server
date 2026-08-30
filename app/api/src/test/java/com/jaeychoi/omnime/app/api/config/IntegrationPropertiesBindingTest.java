package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.ActiveProfiles;

import com.jaeychoi.omnime.infrastructure.security.IntegrationProperties;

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
     * Discord 방언. authorize는 기본값 그대로(scope, 공백)이고 다른 것은 폐기와 방 목록의 모양이다.
     * 폐기가 헤더로 나가면 아무것도 지워지지 않고, 길드 목록을 객체로 읽으면 배열이 통째로 사라진다.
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
        assertThat(dialect.roomsInRootArray())
                .as("/users/@me/guilds는 최상위가 배열이다")
                .isTrue();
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
