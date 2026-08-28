package com.jaeychoi.omnime.domain.user;

/** 소셜 로그인 결과. 기존 회원이면 토큰이, 신규면 가입 토큰이 나온다. */
public sealed interface SignInResult {

    record SignedIn(User user, AccessToken accessToken) implements SignInResult {}

    record SignupRequired(String signupToken, VerifiedIdentity identity) implements SignInResult {}
}
