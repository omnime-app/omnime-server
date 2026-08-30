package com.jaeychoi.omnime.domain.user.auth.port;

import com.jaeychoi.omnime.domain.user.auth.exception.InvalidSocialIdTokenException;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;
import com.jaeychoi.omnime.domain.user.auth.model.VerifiedIdentity;

/**
 * 소셜 제공자의 id_token을 검증하는 포트.
 *
 * <p>도메인은 JWT 구조도 공개키 조회 방식도 알지 못한다. 검증에 실패하면
 * {@link InvalidSocialIdTokenException}을 던진다.
 */
public interface SocialIdTokenVerifier {

    VerifiedIdentity verify(SocialProvider provider, String idToken);
}
