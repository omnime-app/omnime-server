package com.jaeychoi.omnime.app.api.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.jaeychoi.omnime.domain.schedule.shift.ShiftBatchLimit;
import com.jaeychoi.omnime.domain.user.account.ChangeUserTimezone;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.model.SocialIdentity;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;

/**
 * 앱이 고른 시간대(고정했으면 그 지역, 아니면 기기 시간대)를 여기로 올린다. **AI가 "내일 3시"를 푸는
 * 기준이 이 값이라** 상태 코드와 본문 모양이 계약이다.
 */
class MeTimezoneTest {

    private final InMemoryUsers users = new InMemoryUsers();
    private final User me = register("재영", ZoneId.of("America/New_York"));

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new MeController(
                    // 시간대 하나만 부른다. 프로필·닉네임·탈퇴·상한은 이 계약과 관계가 없다.
                    null,
                    null,
                    new ChangeUserTimezone(users),
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    NoPeoplePhotos.create(),
                    TestGuards.allowing(),
                    null,
                    new ShiftBatchLimit(62)))
            .setCustomArgumentResolvers(new FixedAccessToken(me.id(), Instant.parse("2026-09-21T00:00:00Z")))
            .setControllerAdvice(new ApiExceptionHandler())
            .build();

    @Test
    void 바꾼_시간대가_응답에_실린다() throws Exception {
        mockMvc.perform(patch("/v1/me/timezone")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"timezone\":\"Asia/Seoul\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.timezone").value("Asia/Seoul"));
    }

    @Test
    void 알_수_없는_시간대는_400이다() throws Exception {
        mockMvc.perform(patch("/v1/me/timezone")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"timezone\":\"Asia/Seoul_Typo\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 빈_값은_400이다() throws Exception {
        mockMvc.perform(patch("/v1/me/timezone")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"timezone\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    private User register(String nickname, ZoneId timezone) {
        User user = User.create(nickname, timezone);
        SocialIdentity identity =
                new SocialIdentity(UUID.randomUUID(), user.id(), SocialProvider.KAKAO, "sub-" + nickname, null);
        return users.register(user, identity);
    }
}
