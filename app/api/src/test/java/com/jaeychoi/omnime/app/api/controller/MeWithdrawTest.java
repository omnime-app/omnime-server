package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.jaeychoi.omnime.domain.schedule.shift.ShiftBatchLimit;
import com.jaeychoi.omnime.domain.user.account.ChangeNickname;
import com.jaeychoi.omnime.domain.user.account.ChangeUserTimezone;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.account.WithdrawUser;
import com.jaeychoi.omnime.domain.user.account.WithdrawalBlock;
import com.jaeychoi.omnime.domain.user.auth.model.SocialIdentity;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;
import com.jaeychoi.omnime.domain.user.auth.model.VerifiedIdentity;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryRefreshTokens;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;
import com.jaeychoi.omnime.domain.user.withdrawal.WithdrawalReason;

/**
 * 모임에 남은 사람의 탈퇴가 앱에 어떤 응답으로 보이는지 고정한다 — 409 {@code WITHDRAWAL_BLOCKED_BY_TEAMS}와 막는 모임 목록. 어느
 * 모임이 막는지의 규칙은 {@code domain:team}의 시험이 본다.
 */
class MeWithdrawTest {

    private final InMemoryUsers users = new InMemoryUsers();
    private final User me = register();
    private final List<WithdrawalBlock> blocks = new ArrayList<>();
    private final List<UUID> tornDown = new ArrayList<>();

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new MeController(
                    new GetUserProfile(users),
                    new ChangeNickname(users),
                    new ChangeUserTimezone(users),
                    new WithdrawUser(
                            users,
                            new InMemoryRefreshTokens(),
                            List.of(userId -> List.copyOf(blocks)),
                            List.of(tornDown::add),
                            Runnable::run,
                            Clock.systemUTC()),
                    // 이 시험은 탈퇴만 부른다.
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
            .setCustomArgumentResolvers(new FixedAccessToken(me.id(), Instant.parse("2026-10-04T00:00:00Z")))
            .setControllerAdvice(new ApiExceptionHandler())
            .build();

    @Test
    void refusesToWithdrawWhileInATeamAndListsTheTeams() throws Exception {
        UUID owned = UUID.randomUUID();
        UUID joined = UUID.randomUUID();
        blocks.add(new WithdrawalBlock(owned, "주말 등산", "OWNER", "ACTIVE", 3));
        blocks.add(new WithdrawalBlock(joined, "제주 여행", "MEMBER", "ARCHIVED", 1));

        mockMvc.perform(delete("/v1/me"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("WITHDRAWAL_BLOCKED_BY_TEAMS"))
                .andExpect(jsonPath("$.message").value("모임에 있으면 탈퇴할 수 없어요."))
                .andExpect(jsonPath("$.details.length()").value(2))
                .andExpect(jsonPath("$.details[0].teamId").value(owned.toString()))
                .andExpect(jsonPath("$.details[0].name").value("주말 등산"))
                .andExpect(jsonPath("$.details[0].role").value("OWNER"))
                .andExpect(jsonPath("$.details[0].status").value("ACTIVE"))
                .andExpect(jsonPath("$.details[0].memberCount").value(3))
                .andExpect(jsonPath("$.details[1].teamId").value(joined.toString()))
                .andExpect(jsonPath("$.details[1].role").value("MEMBER"))
                .andExpect(jsonPath("$.details[1].status").value("ARCHIVED"));

        assertThat(users.findById(me.id())).as("막히면 아무것도 바뀌지 않는다").isPresent();
        assertThat(tornDown).isEmpty();
    }

    @Test
    void withdrawsWhenNothingBlocks() throws Exception {
        mockMvc.perform(delete("/v1/me")).andExpect(status().isNoContent());

        assertThat(users.findById(me.id())).isEmpty();
        assertThat(tornDown).containsExactly(me.id());
    }

    /** 1.11.0 앱은 본문 없이 부른다. 그 사람들도 탈퇴할 수 있어야 하고, 사유 줄은 생기지 않는다. */
    @Test
    void withdrawsWithoutABodyAndLeavesNoFeedback() throws Exception {
        mockMvc.perform(delete("/v1/me")).andExpect(status().isNoContent());

        assertThat(users.findById(me.id())).isEmpty();
        assertThat(users.feedbacks()).isEmpty();
    }

    @Test
    void otherWithoutDetailIsAccepted() throws Exception {
        mockMvc.perform(withBody("{\"reason\":\"OTHER\"}")).andExpect(status().isNoContent());

        assertThat(users.feedbacks()).singleElement().satisfies(row -> {
            assertThat(row.feedback().reason()).isEqualTo(WithdrawalReason.OTHER);
            assertThat(row.feedback().detail()).isNull();
        });
    }

    @Test
    void otherKeepsTheTrimmedDetail() throws Exception {
        mockMvc.perform(withBody("{\"reason\":\"OTHER\",\"detail\":\"  알림이 너무 많아요  \"}"))
                .andExpect(status().isNoContent());

        assertThat(users.feedbacks())
                .singleElement()
                .satisfies(row -> assertThat(row.feedback().detail()).isEqualTo("알림이 너무 많아요"));
    }

    @Test
    void detailIsIgnoredForAReasonOtherThanOther() throws Exception {
        mockMvc.perform(withBody("{\"reason\":\"SWITCHING_APP\",\"detail\":\"다른 앱\"}"))
                .andExpect(status().isNoContent());

        assertThat(users.feedbacks()).singleElement().satisfies(row -> {
            assertThat(row.feedback().reason()).isEqualTo(WithdrawalReason.SWITCHING_APP);
            assertThat(row.feedback().detail()).isNull();
        });
    }

    @Test
    void refusesADetailOver200CharactersAndDoesNotWithdraw() throws Exception {
        mockMvc.perform(withBody("{\"reason\":\"OTHER\",\"detail\":\"" + "가".repeat(201) + "\"}"))
                .andExpect(status().isBadRequest());

        assertThat(users.findById(me.id())).isPresent();
        assertThat(users.feedbacks()).isEmpty();
    }

    @Test
    void refusesAnUnknownReason() throws Exception {
        mockMvc.perform(withBody("{\"reason\":\"TOO_EXPENSIVE\"}")).andExpect(status().isBadRequest());

        assertThat(users.findById(me.id())).isPresent();
        assertThat(users.feedbacks()).isEmpty();
    }

    @Test
    void refusesABodyWithoutAReason() throws Exception {
        mockMvc.perform(withBody("{\"detail\":\"이유\"}")).andExpect(status().isBadRequest());

        assertThat(users.findById(me.id())).isPresent();
    }

    @Test
    void leavesNoFeedbackWhenBlocked() throws Exception {
        blocks.add(new WithdrawalBlock(UUID.randomUUID(), "주말 등산", "OWNER", "ACTIVE", 3));

        mockMvc.perform(withBody("{\"reason\":\"NOT_USING\"}")).andExpect(status().isConflict());

        assertThat(users.findById(me.id())).isPresent();
        assertThat(users.feedbacks()).isEmpty();
    }

    private static MockHttpServletRequestBuilder withBody(String json) {
        return delete("/v1/me").contentType(MediaType.APPLICATION_JSON).content(json);
    }

    private User register() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        return users.register(
                user,
                SocialIdentity.of(user.id(), new VerifiedIdentity(SocialProvider.KAKAO, "kakao-sub-1", null, false)));
    }
}
