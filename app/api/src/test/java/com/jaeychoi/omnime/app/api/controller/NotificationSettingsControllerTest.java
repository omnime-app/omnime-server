package com.jaeychoi.omnime.app.api.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.model.SocialIdentity;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;
import com.jaeychoi.omnime.domain.user.consent.InMemoryUserConsents;
import com.jaeychoi.omnime.domain.user.notification.GetNotificationSettings;
import com.jaeychoi.omnime.domain.user.notification.InMemoryNotificationSettings;
import com.jaeychoi.omnime.domain.user.notification.UpdateNotificationSettings;

/** 설정 › 알림의 "모임" 줄 — {@code teamEnabled}가 조회에 실리고, 그것만 바꾸는 요청이 다른 갈래를 건드리지 않는다. */
class NotificationSettingsControllerTest {

    private static final Instant NOW = Instant.parse("2026-10-04T03:00:00Z");

    private final InMemoryUsers users = new InMemoryUsers();
    private final InMemoryNotificationSettings settings = new InMemoryNotificationSettings();
    private final User me = register();

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new NotificationSettingsController(
                    new GetNotificationSettings(users, settings),
                    new UpdateNotificationSettings(
                            users, settings, new InMemoryUserConsents(), Clock.fixed(NOW, ZoneOffset.UTC))))
            .setCustomArgumentResolvers(new FixedAccessToken(me.id(), NOW))
            .setControllerAdvice(new ApiExceptionHandler())
            .build();

    @Test
    void startsWithTheTeamCategoryOn() throws Exception {
        mockMvc.perform(get("/v1/me/notification-settings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.teamEnabled").value(true));
    }

    @Test
    void turnsOnlyTheTeamCategoryOffAndReadsItBack() throws Exception {
        mockMvc.perform(patch("/v1/me/notification-settings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"teamEnabled\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.teamEnabled").value(false))
                .andExpect(jsonPath("$.sharedChallengeEnabled").value(true))
                .andExpect(jsonPath("$.pushEnabled").value(true));

        mockMvc.perform(get("/v1/me/notification-settings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.teamEnabled").value(false));
    }

    /** 설정 › 알림의 "근무 종료 후 연장 여부 묻기" — 처음엔 켜져 있고, 그것만 끄면 다른 갈래는 그대로다. */
    @Test
    void theShiftOvertimeAskStartsOnAndTurnsOffAlone() throws Exception {
        mockMvc.perform(get("/v1/me/notification-settings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shiftOvertimeAskEnabled").value(true));

        mockMvc.perform(patch("/v1/me/notification-settings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"shiftOvertimeAskEnabled\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shiftOvertimeAskEnabled").value(false))
                .andExpect(jsonPath("$.teamEnabled").value(true))
                .andExpect(jsonPath("$.pushEnabled").value(true));

        mockMvc.perform(get("/v1/me/notification-settings"))
                .andExpect(jsonPath("$.shiftOvertimeAskEnabled").value(false));
    }

    private User register() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        return users.register(
                user, new SocialIdentity(UUID.randomUUID(), user.id(), SocialProvider.KAKAO, "sub-재영", null));
    }
}
