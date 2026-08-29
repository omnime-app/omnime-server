package com.jaeychoi.omnime.domain.user;

import java.time.ZoneId;

/**
 * 가입 토큰과 프로필로 계정을 만든다.
 *
 * <p>신원은 가입 토큰에서만 읽는다. 요청 본문이 provider나 subject를 함께 보내와도 믿지 않는다.
 * 같은 이메일이 다른 제공자로 이미 가입돼 있어도 병합하지 않는다 — 계정은 {@code (provider, subject)}
 * 단위다.
 */
public class SignUpWithSignupToken {

    private final SignupTokenService signupTokens;
    private final UserRepository users;
    private final TokenPairIssuer tokenPairs;
    private final NicknameGenerator nicknames;
    private final UserProvisioner userProvisioner;

    public SignUpWithSignupToken(
            SignupTokenService signupTokens,
            UserRepository users,
            TokenPairIssuer tokenPairs,
            NicknameGenerator nicknames,
            UserProvisioner userProvisioner) {
        this.signupTokens = signupTokens;
        this.users = users;
        this.tokenPairs = tokenPairs;
        this.nicknames = nicknames;
        this.userProvisioner = userProvisioner;
    }

    public SignInResult.SignedIn signUp(String signupToken, ZoneId timezone) {
        VerifiedIdentity identity = signupTokens.verify(signupToken);

        User user = User.create(nicknames.generate(), timezone);
        User registered = users.register(user, SocialIdentity.of(user.id(), identity));
        userProvisioner.provision(registered.id());

        return new SignInResult.SignedIn(registered, tokenPairs.issueNewSession(registered.id()));
    }
}
