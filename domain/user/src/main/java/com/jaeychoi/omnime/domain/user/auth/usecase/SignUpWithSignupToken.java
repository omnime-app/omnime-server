package com.jaeychoi.omnime.domain.user.auth.usecase;

import java.time.ZoneId;

import com.jaeychoi.omnime.domain.user.account.NicknameAlreadyTakenException;
import com.jaeychoi.omnime.domain.user.account.NicknameGenerator;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.account.UserProvisioner;
import com.jaeychoi.omnime.domain.user.account.UserRepository;
import com.jaeychoi.omnime.domain.user.auth.model.SignInResult;
import com.jaeychoi.omnime.domain.user.auth.model.SocialIdentity;
import com.jaeychoi.omnime.domain.user.auth.model.VerifiedIdentity;
import com.jaeychoi.omnime.domain.user.auth.port.SignupTokenService;

import lombok.RequiredArgsConstructor;

/**
 * 가입 토큰과 프로필로 계정을 만든다.
 *
 * <p>신원은 가입 토큰에서만 읽는다. 요청 본문이 provider나 subject를 함께 보내와도 믿지 않는다.
 * 같은 이메일이 다른 제공자로 이미 가입돼 있어도 병합하지 않는다 — 계정은 {@code (provider, subject)}
 * 단위다.
 *
 * <p><b>가입은 닉네임 충돌로 실패하지 않는다.</b> 계정을 못 만드는 것이 이름이 못생긴 것보다 훨씬
 * 나쁘다. 만들어낸 닉네임이 이미 쓰이고 있으면 숫자 꼬리를 붙여 비켜 간다.
 */
@RequiredArgsConstructor
public class SignUpWithSignupToken {

    /**
     * 후보를 몇 개까지 시도하는지. 무한 루프를 만들지 않기 위한 상한이다. 닉네임은 62^20 크기의
     * 알파벳에서 균등하게 뽑히므로 첫 후보가 걸릴 일부터가 사실상 없고, 걸리더라도 꼬리가 붙은 다음
     * 후보들이 남는다.
     */
    private static final int MAX_NICKNAME_ATTEMPTS = 10;

    private final SignupTokenService signupTokens;
    private final UserRepository users;
    private final TokenPairIssuer tokenPairs;
    private final NicknameGenerator nicknames;
    private final UserProvisioner userProvisioner;

    public SignInResult.SignedIn signUp(String signupToken, ZoneId timezone) {
        VerifiedIdentity identity = signupTokens.verify(signupToken);

        User user = User.create(nicknames.generate(), timezone);
        for (int attempt = 1; attempt <= MAX_NICKNAME_ATTEMPTS; attempt++) {
            User candidate =
                    attempt == 1 ? user : user.withNickname(user.nickname().withSuffix(attempt));
            if (users.existsOtherUserWithNickname(candidate.nickname(), candidate.id())) {
                continue;
            }
            try {
                return register(candidate, identity);
            } catch (NicknameAlreadyTakenException lostTheRace) {
                // 확인과 저장 사이에 다른 가입이 같은 닉네임을 가져갔다. 다음 후보로 넘어간다.
            }
        }
        throw new IllegalStateException(
                "Could not allocate a free nickname within " + MAX_NICKNAME_ATTEMPTS + " attempts");
    }

    private SignInResult.SignedIn register(User user, VerifiedIdentity identity) {
        User registered = users.register(user, SocialIdentity.of(user.id(), identity));
        userProvisioner.provision(registered.id());
        return new SignInResult.SignedIn(registered, tokenPairs.issueNewSession(registered.id()));
    }
}
