package com.jaeychoi.omnime.domain.user;

/** 지원하는 소셜 로그인 제공자. 네 곳 모두 OIDC id_token(RS256)을 발급한다. */
public enum SocialProvider {
    GOOGLE,
    APPLE,
    KAKAO,
    NAVER
}
