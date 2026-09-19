package com.jaeychoi.omnime.infrastructure.integration.caldav;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.time.ZoneId;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

class CalDavPropertiesTest {

    /**
     * 제공자 키에는 밑줄이 있다. 스프링은 대괄호로 감싸지 않은 맵 키에서 밑줄을 지우므로, 설정이 대괄호를
     * 빠뜨리면 키가 {@code navercalendar}로 묶이고 조회가 조용히 실패한다.
     */
    @Test
    void keepsTheUnderscoreInABracketedProviderKey() {
        Binder binder = new Binder(new MapConfigurationPropertySource(Map.of(
                "integration.caldav.providers[naver_calendar].base-url", "https://caldav.calendar.naver.com/",
                "integration.caldav.providers[naver_calendar].default-timezone", "Asia/Seoul",
                "integration.caldav.providers[naver_calendar].uppercase-password", "true")));

        CalDavProperties properties =
                binder.bind("integration.caldav", CalDavProperties.class).get();

        assertThat(properties.server("naver_calendar")).get().satisfies(server -> {
            assertThat(server.baseUrl()).isEqualTo(URI.create("https://caldav.calendar.naver.com/"));
            assertThat(server.defaultTimezone()).isEqualTo(ZoneId.of("Asia/Seoul"));
        });
    }
}
