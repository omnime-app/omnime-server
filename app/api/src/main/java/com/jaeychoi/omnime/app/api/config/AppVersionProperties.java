package com.jaeychoi.omnime.app.api.config;

import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 플랫폼마다 앱이 지켜야 할 버전. {@code minimum}보다 낮은 앱은 업데이트 화면으로 막히고, {@code latest}보다
 * 낮은 앱은 새 버전이 있다는 안내를 한 번 받는다.
 *
 * <p><b>값이 틀리면 서버가 뜨지 않는다.</b> {@code 1.6}이나 {@code 1.6.1}은 되지만 {@code v1.6}이나 빈 값은
 * 안 된다. 앱은 모르는 값을 만나면 막지 않도록 짜여 있지만, 설정 실수는 앱에 닿기 전에 드러나야 한다.
 */
@ConfigurationProperties(prefix = "app-version")
public record AppVersionProperties(Map<String, Platform> platforms) {

    private static final Pattern VERSION = Pattern.compile("\\d+(\\.\\d+){0,2}");

    public AppVersionProperties {
        platforms = platforms == null ? Map.of() : Map.copyOf(platforms);
    }

    public record Platform(String minimum, String latest) {

        public Platform {
            requireVersion("minimum", minimum);
            requireVersion("latest", latest);
        }
    }

    private static void requireVersion(String name, String value) {
        if (value == null || !VERSION.matcher(value).matches()) {
            throw new IllegalArgumentException("app-version " + name + " must look like 1.6.1 but was: " + value);
        }
    }
}
