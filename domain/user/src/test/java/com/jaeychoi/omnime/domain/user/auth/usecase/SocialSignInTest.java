package com.jaeychoi.omnime.domain.user.auth.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.user.account.Nickname;
import com.jaeychoi.omnime.domain.user.account.NicknameAlreadyTakenException;
import com.jaeychoi.omnime.domain.user.account.NicknameGenerator;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.account.UserProvisioner;
import com.jaeychoi.omnime.domain.user.account.UserRepository;
import com.jaeychoi.omnime.domain.user.auth.exception.InvalidSignupTokenException;
import com.jaeychoi.omnime.domain.user.auth.exception.InvalidSocialIdTokenException;
import com.jaeychoi.omnime.domain.user.auth.exception.SocialIdentityAlreadyRegisteredException;
import com.jaeychoi.omnime.domain.user.auth.model.AccessToken;
import com.jaeychoi.omnime.domain.user.auth.model.RefreshToken;
import com.jaeychoi.omnime.domain.user.auth.model.RefreshTokenRecord;
import com.jaeychoi.omnime.domain.user.auth.model.SignInResult;
import com.jaeychoi.omnime.domain.user.auth.model.SocialIdentity;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;
import com.jaeychoi.omnime.domain.user.auth.model.VerifiedIdentity;
import com.jaeychoi.omnime.domain.user.auth.port.RefreshTokenStore;
import com.jaeychoi.omnime.domain.user.auth.port.SignupTokenService;
import com.jaeychoi.omnime.domain.user.auth.port.SocialIdTokenVerifier;
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;

public class SocialSignInTest {

    private static final VerifiedIdentity KAKAO_IDENTITY =
            new VerifiedIdentity(SocialProvider.KAKAO, "kakao-sub-1", "a@example.com", true);

    private final InMemoryUsers users = new InMemoryUsers();
    private final SocialIdTokenVerifier verifier = (provider, idToken) -> {
        if (!"valid".equals(idToken)) {
            throw new InvalidSocialIdTokenException("서명이 유효하지 않다");
        }
        return KAKAO_IDENTITY;
    };
    private final TokenIssuer tokenIssuer =
            userId -> new AccessToken("access-for-" + userId, Instant.parse("2026-01-01T00:30:00Z"));
    private final InMemoryRefreshTokens refreshTokens = new InMemoryRefreshTokens();
    private final TokenPairIssuer tokenPairs = new TokenPairIssuer(tokenIssuer, refreshTokens);
    private final FakeSignupTokens signupTokens = new FakeSignupTokens();
    private final NicknameGenerator nicknames = () -> "generated-nickname";
    private final UserProvisioner userProvisioner = userId -> {};

    private final SignInWithSocialIdToken signIn =
            new SignInWithSocialIdToken(verifier, users, tokenPairs, signupTokens);
    private final SignUpWithSignupToken signUp =
            new SignUpWithSignupToken(signupTokens, users, tokenPairs, nicknames, userProvisioner);

    @Test
    void firstSignInAsksForSignupInsteadOfCreatingAnAccount() {
        SignInResult result = signIn.signIn(SocialProvider.KAKAO, "valid");

        assertThat(result).isInstanceOf(SignInResult.SignupRequired.class);
        assertThat(users.saved).as("가입 전에는 계정을 만들지 않는다").isEmpty();
    }

    @Test
    void signUpCreatesTheAccountAndSignInReturnsItAfterwards() {
        SignInResult.SignupRequired required =
                (SignInResult.SignupRequired) signIn.signIn(SocialProvider.KAKAO, "valid");

        SignInResult.SignedIn created = signUp.signUp(required.signupToken(), ZoneId.of("Asia/Seoul"));

        assertThat(created.user().nickname()).isEqualTo(Nickname.of("generated-nickname"));
        assertThat(created.tokens().accessToken().value())
                .isEqualTo("access-for-" + created.user().id());

        SignInResult second = signIn.signIn(SocialProvider.KAKAO, "valid");

        assertThat(second).isInstanceOf(SignInResult.SignedIn.class);
        assertThat(((SignInResult.SignedIn) second).user().id())
                .isEqualTo(created.user().id());
    }

    /** 계정을 못 만드는 것이 이름이 못생긴 것보다 나쁘다. 충돌하면 숫자 꼬리를 붙여 비켜 간다. */
    @Test
    void signUpStillCreatesTheAccountWhenTheGeneratedNicknameIsTaken() {
        User squatter = User.create("generated-nickname", ZoneId.of("Asia/Seoul"));
        users.register(
                squatter,
                SocialIdentity.of(
                        squatter.id(), new VerifiedIdentity(SocialProvider.GOOGLE, "google-sub-1", null, false)));

        SignInResult.SignupRequired required =
                (SignInResult.SignupRequired) signIn.signIn(SocialProvider.KAKAO, "valid");
        SignInResult.SignedIn created = signUp.signUp(required.signupToken(), ZoneId.of("Asia/Seoul"));

        assertThat(created.user().nickname()).isEqualTo(Nickname.of("generated-nickname2"));
        assertThat(users.findById(created.user().id())).isPresent();
    }

    @Test
    void signUpTrustsOnlyTheSignupTokenForIdentity() {
        SignInResult.SignupRequired required =
                (SignInResult.SignupRequired) signIn.signIn(SocialProvider.KAKAO, "valid");

        signUp.signUp(required.signupToken(), ZoneId.of("Asia/Seoul"));

        assertThat(users.identities).hasSize(1);
        SocialIdentity stored = users.identities.values().iterator().next();
        assertThat(stored.provider()).isEqualTo(SocialProvider.KAKAO);
        assertThat(stored.subject()).isEqualTo("kakao-sub-1");
    }

    @Test
    void invalidIdTokenNeverReachesTheRepository() {
        assertThatThrownBy(() -> signIn.signIn(SocialProvider.KAKAO, "forged"))
                .isInstanceOf(InvalidSocialIdTokenException.class);

        assertThat(users.saved).isEmpty();
    }

    public static final class InMemoryRefreshTokens implements RefreshTokenStore {

        private final Map<String, RefreshTokenRecord> stored = new HashMap<>();
        private int sequence;

        @Override
        public RefreshToken issue(UUID userId, UUID familyId) {
            String value = "refresh-" + (++sequence);
            stored.put(value, new RefreshTokenRecord(value, userId, familyId, false));
            return new RefreshToken(value, familyId, Instant.parse("2026-01-15T00:00:00Z"));
        }

        @Override
        public Optional<RefreshTokenRecord> find(String value) {
            return Optional.ofNullable(stored.get(value));
        }

        @Override
        public boolean markUsed(String value) {
            RefreshTokenRecord record = stored.get(value);
            if (record == null || record.used()) {
                return false;
            }
            stored.put(value, new RefreshTokenRecord(value, record.userId(), record.familyId(), true));
            return true;
        }

        @Override
        public void revokeFamily(UUID userId, UUID familyId) {
            stored.values()
                    .removeIf(record ->
                            record.userId().equals(userId) && record.familyId().equals(familyId));
        }

        @Override
        public void revokeAllForUser(UUID userId) {
            stored.values().removeIf(record -> record.userId().equals(userId));
        }
    }

    private static final class FakeSignupTokens implements SignupTokenService {

        private final Map<String, VerifiedIdentity> issued = new HashMap<>();

        @Override
        public String issue(VerifiedIdentity identity) {
            String token = "signup-" + identity.provider() + "-" + identity.subject();
            issued.put(token, identity);
            return token;
        }

        @Override
        public VerifiedIdentity verify(String signupToken) {
            VerifiedIdentity identity = issued.get(signupToken);
            if (identity == null) {
                throw new InvalidSignupTokenException("알 수 없는 가입 토큰이다");
            }
            return identity;
        }
    }

    public static final class InMemoryUsers implements UserRepository {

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
            if (findBySocial(identity.provider(), identity.subject()).isPresent()) {
                throw new SocialIdentityAlreadyRegisteredException(identity.provider());
            }
            // 실제 저장소에서는 유니크 인덱스가 하는 일이다. 확인을 통과하고도 저장이 막힐 수 있어야 한다.
            if (existsOtherUserWithNickname(user.nickname(), user.id())) {
                throw new NicknameAlreadyTakenException(user.nickname());
            }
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
        public void softDeleteById(UUID userId, Instant deletedAt) {
            saved.remove(userId);
            identities.values().removeIf(identity -> identity.userId().equals(userId));
        }
    }
}
