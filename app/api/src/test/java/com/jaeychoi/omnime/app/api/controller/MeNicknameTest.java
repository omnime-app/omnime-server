package com.jaeychoi.omnime.app.api.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.text.Normalizer;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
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

import com.jaeychoi.omnime.domain.user.ChangeNickname;
import com.jaeychoi.omnime.domain.user.CheckNicknameAvailability;
import com.jaeychoi.omnime.domain.user.GetUserProfile;
import com.jaeychoi.omnime.domain.user.Nickname;
import com.jaeychoi.omnime.domain.user.NicknameAlreadyTakenException;
import com.jaeychoi.omnime.domain.user.RefreshToken;
import com.jaeychoi.omnime.domain.user.RefreshTokenRecord;
import com.jaeychoi.omnime.domain.user.RefreshTokenStore;
import com.jaeychoi.omnime.domain.user.SocialIdentity;
import com.jaeychoi.omnime.domain.user.SocialProvider;
import com.jaeychoi.omnime.domain.user.User;
import com.jaeychoi.omnime.domain.user.UserRepository;
import com.jaeychoi.omnime.domain.user.VerifiedIdentity;
import com.jaeychoi.omnime.domain.user.WithdrawUser;

/**
 * 닉네임 충돌이 클라이언트에게 어떤 응답으로 보이는지 고정한다. iOS는 {@link
 * ApiExceptionHandler.ErrorResponse} 하나만 디코딩하므로 상태 코드와 본문 모양이 계약이다.
 */
class MeNicknameTest {

    private final InMemoryUsers users = new InMemoryUsers();
    private final User me = register("재영", "kakao-sub-1");

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new MeController(
                    new GetUserProfile(users),
                    new ChangeNickname(users),
                    new CheckNicknameAvailability(users),
                    new WithdrawUser(users, new UnusedRefreshTokens())))
            .setCustomArgumentResolvers(new FixedAccessToken(me.id()))
            .setControllerAdvice(new ApiExceptionHandler())
            .build();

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
    void availabilityReportsAFreeNickname() throws Exception {
        mockMvc.perform(get("/v1/me/nickname/availability").param("nickname", "아무도안쓰는이름"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname").value("아무도안쓰는이름"))
                .andExpect(jsonPath("$.available").value(true));
    }

    @Test
    void availabilityReportsANicknameSomeoneElseHas() throws Exception {
        register("다른사람", "kakao-sub-2");

        mockMvc.perform(get("/v1/me/nickname/availability").param("nickname", "다른사람"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(false));
    }

    /** 조합형으로 친 한글도 이미 쓰이는 이름이다. 응답의 닉네임은 실제로 저장될 완성형이다. */
    @Test
    void availabilityFoldsUnicodeNormalisationBeforeAnswering() throws Exception {
        register("다른사람", "kakao-sub-2");

        mockMvc.perform(get("/v1/me/nickname/availability")
                        .param("nickname", Normalizer.normalize("다른사람", Normalizer.Form.NFD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname").value("다른사람"))
                .andExpect(jsonPath("$.available").value(false));
    }

    @Test
    void availabilityReportsYourOwnCurrentNicknameAsFree() throws Exception {
        mockMvc.perform(get("/v1/me/nickname/availability").param("nickname", "재영"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(true));
    }

    @Test
    void aNicknameThatIsOnlyWhitespaceIsARejectedRequest() throws Exception {
        mockMvc.perform(patchNickname("   ")).andExpect(status().isBadRequest());

        mockMvc.perform(get("/v1/me/nickname/availability").param("nickname", "   "))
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

    /** 컨트롤러가 읽는 것은 {@code sub} 하나뿐이다. 필터 체인 없이 그 값만 넣어 준다. */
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
                    .issuedAt(Instant.parse("2026-01-01T00:00:00Z"))
                    .expiresAt(Instant.parse("2026-01-01T00:30:00Z"))
                    .build();
        }
    }

    private static final class InMemoryUsers implements UserRepository {

        private final Map<UUID, User> saved = new HashMap<>();
        private final Map<UUID, SocialIdentity> identities = new HashMap<>();

        @Override
        public Optional<User> findById(UUID userId) {
            return Optional.ofNullable(saved.get(userId));
        }

        @Override
        public Optional<User> findBySocial(SocialProvider provider, String subject) {
            return identities.values().stream()
                    .filter(identity -> identity.provider() == provider
                            && identity.subject().equals(subject))
                    .findFirst()
                    .map(identity -> saved.get(identity.userId()));
        }

        @Override
        public boolean existsOtherUserWithNickname(Nickname nickname, UUID userId) {
            return saved.values().stream()
                    .anyMatch(user ->
                            !user.id().equals(userId) && user.nickname().key().equals(nickname.key()));
        }

        @Override
        public Optional<SocialIdentity> findIdentityByUserId(UUID userId) {
            return identities.values().stream()
                    .filter(identity -> identity.userId().equals(userId))
                    .findFirst();
        }

        @Override
        public User register(User user, SocialIdentity identity) {
            saved.put(user.id(), user);
            identities.put(identity.id(), identity);
            return user;
        }

        @Override
        public User save(User user) {
            if (existsOtherUserWithNickname(user.nickname(), user.id())) {
                throw new NicknameAlreadyTakenException(user.nickname());
            }
            saved.put(user.id(), user);
            return user;
        }

        @Override
        public void deleteById(UUID userId) {
            saved.remove(userId);
            identities.values().removeIf(identity -> identity.userId().equals(userId));
        }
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
