package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.text.Normalizer;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.jaeychoi.omnime.domain.schedule.shift.ShiftBatchLimit;
import com.jaeychoi.omnime.domain.user.account.ChangeNickname;
import com.jaeychoi.omnime.domain.user.account.ChangeUserTimezone;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.account.WithdrawUser;
import com.jaeychoi.omnime.domain.user.auth.model.RefreshToken;
import com.jaeychoi.omnime.domain.user.auth.model.RefreshTokenRecord;
import com.jaeychoi.omnime.domain.user.auth.model.SocialIdentity;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;
import com.jaeychoi.omnime.domain.user.auth.model.VerifiedIdentity;
import com.jaeychoi.omnime.domain.user.auth.port.RefreshTokenStore;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;

/**
 * 닉네임 충돌이 클라이언트에게 어떤 응답으로 보이는지 고정한다. iOS는 {@link
 * ApiExceptionHandler.ErrorResponse} 하나만 디코딩하므로 상태 코드와 본문 모양이 계약이다.
 */
class MeNicknameTest {

    private final InMemoryUsers users = new InMemoryUsers();
    private final User me = register("재영", "kakao-sub-1");

    private final MockMvc mockMvc = mockMvcWith(TestGuards.allowing());

    private MockMvc mockMvcWith(VisibleTextGuard guard) {
        return MockMvcBuilders.standaloneSetup(new MeController(
                        new GetUserProfile(users),
                        new ChangeNickname(users),
                        new ChangeUserTimezone(users),
                        new WithdrawUser(
                                users,
                                new UnusedRefreshTokens(),
                                List.of(),
                                List.of(),
                                Runnable::run,
                                Clock.systemUTC()),
                        // 이 테스트가 부르는 것은 닉네임 하나뿐이라 상한들은 비워 둔다. 여기서 진짜를
                        // 세우려면 잡 저장소와 연동 저장소 대역이 함께 와야 하고, 그것들은 닉네임 충돌
                        // 계약과 아무 관계가 없다 -- 들어오면 무엇이 이 테스트의 주장인지가 흐려진다.
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        NoPeoplePhotos.create(),
                        guard,
                        null,
                        new ShiftBatchLimit(62)))
                .setCustomArgumentResolvers(new FixedAccessToken(me.id(), Instant.parse("2026-01-01T00:00:00Z")))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    /** 닉네임은 모임·일정에서 남에게 보인다. 금칙어가 들어 있으면 띄어 써도 422이고 어느 칸인지를 싣는다. */
    @Test
    void aNicknameWithABannedWordIsRejectedWithTheFieldName() throws Exception {
        mockMvcWith(TestGuards.banning("시발"))
                .perform(patchNickname("시 . 발 사람"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CONTENT_NOT_ALLOWED"))
                .andExpect(jsonPath("$.details[0].field").value("nickname"));
        assertThat(users.findById(me.id()).orElseThrow().nickname().value()).isEqualTo("재영");
    }

    @Test
    void changingToANicknameSomeoneElseHasIsAConflict() throws Exception {
        register("다른사람", "kakao-sub-2");

        mockMvc.perform(patchNickname("다른사람"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.message").value("Nickname is already taken: 다른사람"));
    }

    @Test
    void changingToADifferentlyCasedVersionOfSomeoneElsesNicknameIsAConflict() throws Exception {
        register("Somebody", "kakao-sub-2");

        mockMvc.perform(patchNickname("SOMEBODY")).andExpect(status().isConflict());
    }

    /** 조합형으로 친 한글은 바이트가 다르지만 눈에는 같다. 이미 쓰이는 이름이므로 충돌이다. */
    @Test
    void changingToADecomposedFormOfSomeoneElsesNicknameIsAConflict() throws Exception {
        register("다른사람", "kakao-sub-2");

        mockMvc.perform(patchNickname(Normalizer.normalize("다른사람", Normalizer.Form.NFD)))
                .andExpect(status().isConflict());
    }

    @Test
    void changingToYourOwnCurrentNicknameSucceeds() throws Exception {
        mockMvc.perform(patchNickname("재영"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname").value("재영"));
    }

    @Test
    void changingToAFreeNicknameSucceedsAndStoresTheNormalisedForm() throws Exception {
        mockMvc.perform(patchNickname("  김   재영  "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname").value("김 재영"));
    }

    @Test
    void aNicknameThatIsOnlyWhitespaceIsARejectedRequest() throws Exception {
        mockMvc.perform(patchNickname("   ")).andExpect(status().isBadRequest());
    }

    /**
     * 줄 바꿈 없는 공백(NBSP)은 {@code @NotBlank}를 통과하고 {@code Nickname} 정규화에서 걸린다.
     * 도메인이 던지는 {@code InvalidNicknameException}이 어떤 응답으로 보이는지 여기서 고정한다.
     */
    @Test
    void aNicknameThatIsOnlyNonBreakingSpaceIsRejectedByTheDomain() throws Exception {
        mockMvc.perform(patchNickname("\u00A0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Nickname must not be blank"));
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder patchNickname(
            String nickname) {
        return patch("/v1/me/nickname")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"nickname\":\"" + nickname + "\"}");
    }

    private User register(String nickname, String subject) {
        User user = User.create(nickname, ZoneId.of("Asia/Seoul"));
        return users.register(
                user, SocialIdentity.of(user.id(), new VerifiedIdentity(SocialProvider.KAKAO, subject, null, false)));
    }

    /** 이 테스트는 탈퇴를 부르지 않는다. 컨트롤러를 세우는 데만 필요한 자리다. */
    private static final class UnusedRefreshTokens implements RefreshTokenStore {

        @Override
        public RefreshToken issue(UUID userId, UUID familyId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<RefreshTokenRecord> find(String value) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean markUsed(String value) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void revokeFamily(UUID userId, UUID familyId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void revokeAllForUser(UUID userId) {
            throw new UnsupportedOperationException();
        }
    }
}
