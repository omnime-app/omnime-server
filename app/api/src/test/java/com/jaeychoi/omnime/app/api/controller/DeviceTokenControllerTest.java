package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import com.jaeychoi.omnime.domain.notification.DeviceToken;
import com.jaeychoi.omnime.domain.notification.DeviceTokenRepository;
import com.jaeychoi.omnime.domain.notification.PushEnvironment;
import com.jaeychoi.omnime.domain.notification.PushProvider;
import com.jaeychoi.omnime.domain.notification.RegisterDeviceToken;
import com.jaeychoi.omnime.domain.notification.UnregisterDeviceToken;

/**
 * 등록·해제의 HTTP 계약. 해제가 본문으로 토큰을 받는 것이 이 스택에서 실제로 동작하는지 여기서
 * 확인한다 — 경로에 두면 액세스 로그에 수신 주소가 그대로 남는다.
 */
class DeviceTokenControllerTest {

    private static final Instant NOW = Instant.parse("2026-08-31T00:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();
    private static final String TOKEN = "5cf1b0aa11";

    private final FakeDeviceTokens deviceTokens = new FakeDeviceTokens();

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new DeviceTokenController(
                    new RegisterDeviceToken(deviceTokens, PushEnvironment.SANDBOX, Clock.fixed(NOW, ZoneOffset.UTC)),
                    new UnregisterDeviceToken(deviceTokens)))
            .setCustomArgumentResolvers(new FixedAccessToken(USER_ID))
            .setControllerAdvice(new ApiExceptionHandler())
            .build();

    @Test
    void registersTheDeviceOfTheAuthenticatedUser() throws Exception {
        mockMvc.perform(post("/v1/me/device-tokens")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"token":"%s","platform":"IOS","provider":"APNS","environment":"PRODUCTION"}
                                """
                                        .formatted(TOKEN)))
                .andExpect(status().isNoContent());

        assertThat(deviceTokens.all())
                .singleElement()
                .extracting(DeviceToken::userId, DeviceToken::environment)
                .containsExactly(USER_ID, PushEnvironment.PRODUCTION);
    }

    @Test
    void fallsBackToTheServerEnvironmentWhenTheRequestOmitsIt() throws Exception {
        mockMvc.perform(post("/v1/me/device-tokens")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"token":"%s","platform":"IOS","provider":"APNS"}
                                """
                                        .formatted(TOKEN)))
                .andExpect(status().isNoContent());

        assertThat(deviceTokens.all().getFirst().environment()).isEqualTo(PushEnvironment.SANDBOX);
    }

    /** 제공자를 플랫폼에서 유추하지 않는다. 빠뜨린 요청은 조용히 APNs로 가지 않고 거절된다. */
    @Test
    void rejectsARegistrationWithoutAProvider() throws Exception {
        mockMvc.perform(post("/v1/me/device-tokens")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"token":"%s","platform":"IOS"}
                                """
                                        .formatted(TOKEN)))
                .andExpect(status().isBadRequest());
    }

    /** 로그아웃이 놓지 않으면 그 기기에 다음으로 로그인한 사람이 앞사람의 알림을 받는다. */
    @Test
    void releasesTheTokenThroughTheRequestBodySoItNeverEntersTheUrl() throws Exception {
        register();

        mockMvc.perform(delete("/v1/me/device-tokens")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"token":"%s","provider":"APNS"}
                                """
                                        .formatted(TOKEN)))
                .andExpect(status().isNoContent());

        assertThat(deviceTokens.all()).isEmpty();
    }

    private void register() throws Exception {
        mockMvc.perform(post("/v1/me/device-tokens")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"token":"%s","platform":"IOS","provider":"APNS"}
                                """
                                        .formatted(TOKEN)))
                .andExpect(status().isNoContent());
    }

    private record FixedAccessToken(UUID userId) implements HandlerMethodArgumentResolver {

        @Override
        public boolean supportsParameter(MethodParameter parameter) {
            return Jwt.class.equals(parameter.getParameterType());
        }

        @Override
        public Object resolveArgument(
                MethodParameter parameter,
                ModelAndViewContainer container,
                NativeWebRequest request,
                WebDataBinderFactory binderFactory) {
            return Jwt.withTokenValue("access")
                    .header("alg", "HS256")
                    .subject(userId.toString())
                    .issuedAt(NOW)
                    .expiresAt(NOW.plus(Duration.ofMinutes(30)))
                    .build();
        }
    }

    private static final class FakeDeviceTokens implements DeviceTokenRepository {

        private final Map<String, DeviceToken> rows = new LinkedHashMap<>();

        @Override
        public DeviceToken register(DeviceToken deviceToken) {
            rows.put(key(deviceToken.provider(), deviceToken.token()), deviceToken);
            return deviceToken;
        }

        @Override
        public List<DeviceToken> findAllByUserIdAndProvider(UUID userId, PushProvider provider) {
            return rows.values().stream()
                    .filter(row -> row.userId().equals(userId) && row.provider() == provider)
                    .toList();
        }

        @Override
        public void deleteByUserIdAndProviderAndToken(UUID userId, PushProvider provider, String token) {
            rows.entrySet()
                    .removeIf(entry -> entry.getKey().equals(key(provider, token))
                            && entry.getValue().userId().equals(userId));
        }

        @Override
        public void deleteByProviderAndToken(PushProvider provider, String token) {
            rows.remove(key(provider, token));
        }

        List<DeviceToken> all() {
            return List.copyOf(rows.values());
        }

        private static String key(PushProvider provider, String token) {
            return provider + ":" + token;
        }
    }
}
