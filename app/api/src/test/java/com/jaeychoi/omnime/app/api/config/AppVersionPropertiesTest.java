package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/**
 * 이 값이 틀리면 모든 앱이 막히거나 아무도 막히지 않는다. 어느 쪽이든 조용히 일어나므로 <b>서버가 뜰 때
 * 드러나야 한다.</b>
 */
class AppVersionPropertiesTest {

    @Test
    void acceptsVersionsWithOneToThreeParts() {
        AppVersionProperties properties = bind(Map.of(
                "app-version.platforms.ios.minimum", "1.6",
                "app-version.platforms.ios.latest", "1.7.0"));

        assertThat(properties.platforms().get("ios").minimum()).isEqualTo("1.6");
        assertThat(properties.platforms().get("ios").latest()).isEqualTo("1.7.0");
    }

    @Test
    void refusesAVersionThatIsNotNumbers() {
        assertThatThrownBy(() -> bind(Map.of(
                        "app-version.platforms.ios.minimum", "v1.6",
                        "app-version.platforms.ios.latest", "1.7.0")))
                .hasRootCauseInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void refusesAMissingVersion() {
        assertThatThrownBy(() -> bind(Map.of("app-version.platforms.ios.latest", "1.7.0")))
                .hasRootCauseInstanceOf(IllegalArgumentException.class);
    }

    /** 기본값은 아무도 막지 않는다. 배포 설정이 비어 있어도 앱이 막히지 않아야 한다. */
    @Test
    void theShippedDefaultBlocksNobody() throws Exception {
        String yaml = new String(getClass()
                .getResourceAsStream("/config/application-app-version.yml")
                .readAllBytes());

        assertThat(yaml).contains("${APP_IOS_MINIMUM_VERSION:0.0.0}").contains("${APP_IOS_LATEST_VERSION:0.0.0}");
    }

    private static AppVersionProperties bind(Map<String, String> values) {
        return new Binder(new MapConfigurationPropertySource(values))
                .bind("app-version", AppVersionProperties.class)
                .get();
    }
}
