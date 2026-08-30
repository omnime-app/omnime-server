package com.jaeychoi.omnime.infrastructure.integration.discord;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;

import org.junit.jupiter.api.Test;

/**
 * Gateway 접속 설정의 기본값과 이어 붙일 주소 조립.
 *
 * <p>이어 붙일 때 버전과 인코딩이 갈리면 그 세션만 다른 모양의 프레임을 받는다. 처음 접속은 멀쩡한데
 * 재접속 뒤부터 읽지 못하는, 재현하기 어려운 실패다.
 */
class DiscordGatewayPropertiesTest {

    /** 적지 않으면 켜져 있다. 이 스위치는 켜는 장치가 아니라 개발 중에 끄는 장치다. */
    @Test
    void staysOnWhenNobodySaidOtherwise() {
        assertThat(new DiscordGatewayProperties(null, null).isEnabled()).isTrue();
        assertThat(new DiscordGatewayProperties(false, null).isEnabled()).isFalse();
    }

    /** 버전과 인코딩이 주소에 박혀 있어야 Discord가 기본 버전을 올려도 프레임 모양이 그대로다. */
    @Test
    void pinsTheGatewayVersionAndEncodingByDefault() {
        assertThat(new DiscordGatewayProperties(null, null).url())
                .hasToString("wss://gateway.discord.gg/?v=10&encoding=json");
    }

    /** READY가 준 주소는 호스트까지만이다. 질의는 우리 주소의 것을 그대로 붙인다. */
    @Test
    void carriesTheSameVersionAndEncodingOverToTheResumeAddress() {
        DiscordGatewayProperties properties = new DiscordGatewayProperties(null, null);

        assertThat(properties.resumingAt("wss://gateway-us-east1-b.discord.gg"))
                .hasToString("wss://gateway-us-east1-b.discord.gg/?v=10&encoding=json");
        assertThat(properties.resumingAt("wss://gateway-us-east1-b.discord.gg/"))
                .as("끝의 슬래시가 하나 더 붙어 오는 경우")
                .hasToString("wss://gateway-us-east1-b.discord.gg/?v=10&encoding=json");
    }

    /** 이어 붙일 주소를 받지 못했으면 처음 붙는 주소로 돌아간다. 그러면 새 세션이 열린다. */
    @Test
    void fallsBackToTheEntryAddressWhenReadyNeverNamedAResumeHost() {
        DiscordGatewayProperties properties =
                new DiscordGatewayProperties(null, URI.create("wss://gateway.discord.gg/?v=10&encoding=json"));

        assertThat(properties.resumingAt(null)).isEqualTo(properties.url());
        assertThat(properties.resumingAt(" ")).isEqualTo(properties.url());
    }
}
