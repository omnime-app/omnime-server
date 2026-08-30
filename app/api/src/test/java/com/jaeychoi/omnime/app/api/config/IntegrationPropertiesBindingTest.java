package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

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
     * 폐기가 헤더로 나가면 아무것도 지워지지 않고, 방 목록을 객체로 읽으면 길드 배열이 통째로 사라진다.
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
     * user 토큰으로 채널 목록을 여는 스코프가 문서에 없어 방 = 길드다. email은 계정 특정에 필요 없고,
     * messages.read는 문서상 로컬 RPC 전용이며, bot은 동의 흐름 자체가 다르다.
     */
    @Test
    void asksDiscordOnlyForTheScopesThatIdentifyTheAccountAndListItsGuilds() {
        assertThat(String.join(" ", properties.oauth().get("discord").scopes())).isEqualTo("identify guilds");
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
