package com.jaeychoi.omnime.domain.user.auth.usecase;

import java.time.Clock;
import java.time.Duration;
import java.util.Optional;

import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.account.UserRepository;
import com.jaeychoi.omnime.domain.user.account.WithdrawnUser;
import com.jaeychoi.omnime.domain.user.auth.model.SignInResult;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;
import com.jaeychoi.omnime.domain.user.auth.model.VerifiedIdentity;
import com.jaeychoi.omnime.domain.user.auth.port.RestoreTokenService;
import com.jaeychoi.omnime.domain.user.auth.port.SignupTokenService;
import com.jaeychoi.omnime.domain.user.auth.port.SocialIdTokenVerifier;

import lombok.RequiredArgsConstructor;

/**
 * 앱 SDK가 받은 id_token으로 로그인한다. 계정이 없으면 가입 절차로 넘긴다.
 *
 * <p><b>탈퇴 유예 중인 계정이면 가입으로 넘기지 않고 복구를 권한다.</b> 탈퇴해도 그 소셜 계정은 유예
 * 기간 동안 묶여 있어 새로 가입할 수 없다 — 무료 한도가 사용자별로 세어져, 막지 않으면 탈퇴·재가입으로
 * 한도를 되돌릴 수 있었다.
 *
 * <p>유예가 끝났는데 익명화가 아직 돌지 않은 계정이면 그 자리에서 소셜 신원만 풀고 가입으로 넘긴다.
 * 익명화 작업의 주기가 사용자의 가입을 붙잡아 두지 않게 한다.
 */
@RequiredArgsConstructor
public class SignInWithSocialIdToken {

    private final SocialIdTokenVerifier verifier;
    private final UserRepository users;
    private final TokenPairIssuer tokenPairs;
    private final SignupTokenService signupTokens;
    private final RestoreTokenService restoreTokens;
    private final Duration withdrawalGracePeriod;
    private final Clock clock;

    public SignInResult signIn(SocialProvider provider, String idToken) {
        VerifiedIdentity identity = verifier.verify(provider, idToken);

        Optional<User> active = users.findBySocial(provider, identity.subject());
        if (active.isPresent()) {
            User user = active.get();
            return new SignInResult.SignedIn(user, tokenPairs.issueNewSession(user.id()));
        }

        Optional<WithdrawnUser> withdrawn = users.findWithdrawnBySocial(provider, identity.subject());
        if (withdrawn.isPresent()) {
            WithdrawnUser account = withdrawn.get();
            if (account.isRestorable(clock.instant(), withdrawalGracePeriod)) {
                return new SignInResult.RestoreAvailable(
                        restoreTokens.issue(account.user().id()), account.restorableUntil(withdrawalGracePeriod));
            }
            users.releaseIdentity(account.user().id());
        }

        return new SignInResult.SignupRequired(signupTokens.issue(identity), identity);
    }
}
