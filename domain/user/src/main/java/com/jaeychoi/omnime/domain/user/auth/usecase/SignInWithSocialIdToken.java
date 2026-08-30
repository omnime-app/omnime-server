package com.jaeychoi.omnime.domain.user.auth.usecase;

import com.jaeychoi.omnime.domain.user.account.UserRepository;
import com.jaeychoi.omnime.domain.user.auth.model.SignInResult;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;
import com.jaeychoi.omnime.domain.user.auth.model.VerifiedIdentity;
import com.jaeychoi.omnime.domain.user.auth.port.SignupTokenService;
import com.jaeychoi.omnime.domain.user.auth.port.SocialIdTokenVerifier;

import lombok.RequiredArgsConstructor;

/** 앱 SDK가 받은 id_token으로 로그인한다. 계정이 없으면 가입 절차로 넘긴다. */
@RequiredArgsConstructor
public class SignInWithSocialIdToken {

    private final SocialIdTokenVerifier verifier;
    private final UserRepository users;
    private final TokenPairIssuer tokenPairs;
    private final SignupTokenService signupTokens;

    public SignInResult signIn(SocialProvider provider, String idToken) {
        VerifiedIdentity identity = verifier.verify(provider, idToken);

        return users.findBySocial(provider, identity.subject())
                .<SignInResult>map(user -> new SignInResult.SignedIn(user, tokenPairs.issueNewSession(user.id())))
                .orElseGet(() -> new SignInResult.SignupRequired(signupTokens.issue(identity), identity));
    }
}
