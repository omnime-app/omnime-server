package com.jaeychoi.omnime.domain.user.auth.model;

import com.jaeychoi.omnime.domain.user.account.User;

/** 소셜 로그인 결과. 기존 회원이면 토큰이, 신규면 가입 토큰이 나온다. */
public sealed interface SignInResult {

    record SignedIn(User user, IssuedTokens tokens) implements SignInResult {}

    record SignupRequired(String signupToken, VerifiedIdentity identity) implements SignInResult {}
}
