package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.jaeychoi.omnime.domain.notification.DeviceToken;
import com.jaeychoi.omnime.domain.notification.InMemoryActiveUsers;
import com.jaeychoi.omnime.domain.notification.InMemoryDeviceTokenRepository;
import com.jaeychoi.omnime.domain.notification.PushEnvironment;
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

    private final InMemoryDeviceTokenRepository deviceTokens = new InMemoryDeviceTokenRepository();

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new DeviceTokenController(
                    new RegisterDeviceToken(
                            new InMemoryActiveUsers().with(USER_ID),
                            deviceTokens,
                            PushEnvironment.SANDBOX,
                            Clock.fixed(NOW, ZoneOffset.UTC)),
                    new UnregisterDeviceToken(deviceTokens)))
            .setCustomArgumentResolvers(new FixedAccessToken(USER_ID, NOW))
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
}
