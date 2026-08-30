package com.jaeychoi.omnime.domain.user.auth.port;

import com.jaeychoi.omnime.domain.user.auth.model.VerifiedIdentity;

/**
 * 가입 절차용 단기 토큰 포트.
 *
 * <p>소셜 인증은 끝났지만 계정이 아직 없는 상태를 서버 상태 없이 이어 준다. 신원은 이 토큰 안에만
 * 있으므로 가입 요청이 provider나 subject를 함께 보내와도 믿지 않는다.
 */
public interface SignupTokenService {

    String issue(VerifiedIdentity identity);

    VerifiedIdentity verify(String signupToken);
}
