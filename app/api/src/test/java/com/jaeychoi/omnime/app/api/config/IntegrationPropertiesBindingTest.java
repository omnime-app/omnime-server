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
