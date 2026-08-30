package com.jaeychoi.omnime.domain.user.auth.model;

/**
 * 지원하는 소셜 로그인 제공자. 세 곳 모두 OIDC id_token(RS256)을 발급한다.
 *
 * <p>네이버는 제외한다. {@code nid.naver.com}에 OIDC 디스커버리 문서와 JWKS가 응답하지만
 * 일반 애플리케이션에는 id_token을 발급하지 않는다. 디스커버리 문서가 있다는 이유로 다시
 * 추가하지 않는다.
 */
public enum SocialProvider {
    GOOGLE,
    APPLE,
    KAKAO
}
