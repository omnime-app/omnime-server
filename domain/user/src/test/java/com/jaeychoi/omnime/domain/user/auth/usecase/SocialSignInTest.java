package com.jaeychoi.omnime.domain.user.auth.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.user.account.Nickname;
import com.jaeychoi.omnime.domain.user.account.NicknameGenerator;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.account.UserProvisioner;
import com.jaeychoi.omnime.domain.user.auth.exception.InvalidRestoreTokenException;
import com.jaeychoi.omnime.domain.user.auth.exception.InvalidSignupTokenException;
import com.jaeychoi.omnime.domain.user.auth.exception.InvalidSocialIdTokenException;
import com.jaeychoi.omnime.domain.user.auth.exception.SocialIdentityAlreadyRegisteredException;
import com.jaeychoi.omnime.domain.user.auth.model.AccessToken;
import com.jaeychoi.omnime.domain.user.auth.model.SignInResult;
import com.jaeychoi.omnime.domain.user.auth.model.SocialIdentity;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;
import com.jaeychoi.omnime.domain.user.auth.model.VerifiedIdentity;
import com.jaeychoi.omnime.domain.user.auth.port.RestoreTokenService;
import com.jaeychoi.omnime.domain.user.auth.port.SignupTokenService;
import com.jaeychoi.omnime.domain.user.auth.port.SocialIdTokenVerifier;
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;

public class SocialSignInTest {

    private static final VerifiedIdentity KAKAO_IDENTITY =
            new VerifiedIdentity(SocialProvider.KAKAO, "kakao-sub-1", "a@example.com", true);
    private static final Instant NOW = Instant.parse("2026-02-01T00:00:00Z");
    private static final Duration GRACE = Duration.ofDays(30);
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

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
    private final FakeRestoreTokens restoreTokens = new FakeRestoreTokens();
    private final NicknameGenerator nicknames = () -> "generated-nickname";
    private final UserProvisioner userProvisioner = userId -> {};

    private final SignInWithSocialIdToken signIn = new SignInWithSocialIdToken(
            verifier, users, tokenPairs, signupTokens, restoreTokens, GRACE, Clock.fixed(NOW, ZoneOffset.UTC));
    private final SignUpWithSignupToken signUp =
            new SignUpWithSignupToken(signupTokens, users, tokenPairs, nicknames, userProvisioner);

    @Test
    void firstSignInAsksForSignupInsteadOfCreatingAnAccount() {
        SignInResult result = signIn.signIn(SocialProvider.KAKAO, "valid");

        assertThat(result).isInstanceOf(SignInResult.SignupRequired.class);
        assertThat(users.saved()).as("가입 전에는 계정을 만들지 않는다").isEmpty();
    }

    @Test
    void signUpCreatesTheAccountAndSignInReturnsItAfterwards() {
        SignInResult.SignupRequired required =
                (SignInResult.SignupRequired) signIn.signIn(SocialProvider.KAKAO, "valid");

        SignInResult.SignedIn created = signUp.signUp(required.signupToken(), SEOUL);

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
        User squatter = User.create("generated-nickname", SEOUL);
        users.register(
                squatter,
                SocialIdentity.of(
                        squatter.id(), new VerifiedIdentity(SocialProvider.GOOGLE, "google-sub-1", null, false)));

        SignInResult.SignupRequired required =
                (SignInResult.SignupRequired) signIn.signIn(SocialProvider.KAKAO, "valid");
        SignInResult.SignedIn created = signUp.signUp(required.signupToken(), SEOUL);

        assertThat(created.user().nickname()).isEqualTo(Nickname.of("generated-nickname2"));
        assertThat(users.findById(created.user().id())).isPresent();
    }

    @Test
    void signUpTrustsOnlyTheSignupTokenForIdentity() {
        SignInResult.SignupRequired required =
                (SignInResult.SignupRequired) signIn.signIn(SocialProvider.KAKAO, "valid");

        signUp.signUp(required.signupToken(), SEOUL);

        assertThat(users.identities()).hasSize(1);
        SocialIdentity stored = users.identities().getFirst();
        assertThat(stored.provider()).isEqualTo(SocialProvider.KAKAO);
        assertThat(stored.subject()).isEqualTo("kakao-sub-1");
    }

    @Test
    void invalidIdTokenNeverReachesTheRepository() {
        assertThatThrownBy(() -> signIn.signIn(SocialProvider.KAKAO, "forged"))
                .isInstanceOf(InvalidSocialIdTokenException.class);

        assertThat(users.saved()).isEmpty();
    }

    /** 탈퇴 유예 중인 소셜 계정은 새로 가입시키지 않고 복구를 권한다. 무료 한도를 탈퇴·재가입으로 되돌리지 못한다. */
    @Test
    void offersRestoreWhenTheAccountIsWithinTheWithdrawalGracePeriod() {
        Instant withdrawnAt = NOW.minus(Duration.ofDays(10));
        User withdrawn = signUpAndWithdraw(withdrawnAt);

        SignInResult result = signIn.signIn(SocialProvider.KAKAO, "valid");

        assertThat(result).isInstanceOf(SignInResult.RestoreAvailable.class);
        SignInResult.RestoreAvailable restore = (SignInResult.RestoreAvailable) result;
        assertThat(restoreTokens.verify(restore.restoreToken())).isEqualTo(withdrawn.id());
        assertThat(restore.restorableUntil()).isEqualTo(withdrawnAt.plus(GRACE));
        assertThat(users.identities()).as("유예 동안 소셜 신원은 그대로 묶여 있다").hasSize(1);
    }

    @Test
    void signUpIsRejectedWhileTheAccountIsWithinTheGracePeriod() {
        SignInResult.SignupRequired required =
                (SignInResult.SignupRequired) signIn.signIn(SocialProvider.KAKAO, "valid");
        User created = signUp.signUp(required.signupToken(), SEOUL).user();
        users.softDeleteById(created.id(), NOW.minus(Duration.ofDays(1)));

        assertThatThrownBy(() -> signUp.signUp(required.signupToken(), SEOUL))
                .isInstanceOf(SocialIdentityAlreadyRegisteredException.class);
    }

    /** 유예가 끝났으면 익명화 작업을 기다리지 않고 같은 소셜 계정으로 새로 가입하게 한다. */
    @Test
    void asksForSignupAgainOnceTheGracePeriodIsOver() {
        User withdrawn = signUpAndWithdraw(NOW.minus(GRACE).minus(Duration.ofDays(1)));

        SignInResult result = signIn.signIn(SocialProvider.KAKAO, "valid");

        assertThat(result).isInstanceOf(SignInResult.SignupRequired.class);
        SignInResult.SignedIn again = signUp.signUp(((SignInResult.SignupRequired) result).signupToken(), SEOUL);
        assertThat(again.user().id()).isNotEqualTo(withdrawn.id());
    }

    private User signUpAndWithdraw(Instant withdrawnAt) {
        SignInResult.SignupRequired required =
                (SignInResult.SignupRequired) signIn.signIn(SocialProvider.KAKAO, "valid");
        User user = signUp.signUp(required.signupToken(), SEOUL).user();
        users.softDeleteById(user.id(), withdrawnAt);
        return user;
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

    private static final class FakeRestoreTokens implements RestoreTokenService {

        private static final String PREFIX = "restore-";

        @Override
        public String issue(UUID userId) {
            return PREFIX + userId;
        }

        @Override
        public UUID verify(String restoreToken) {
            if (!restoreToken.startsWith(PREFIX)) {
                throw new InvalidRestoreTokenException("알 수 없는 복구 토큰이다");
            }
            return UUID.fromString(restoreToken.substring(PREFIX.length()));
        }
    }
}
