package com.jaeychoi.omnime.domain.user.auth.model;

import java.time.Instant;

import com.jaeychoi.omnime.domain.user.account.User;

/**
 * 소셜 로그인 결과. 기존 회원이면 토큰이, 신규면 가입 토큰이 나온다. 탈퇴 유예 중인 계정이면 복구 토큰이
 * 나온다 — 그 소셜 계정으로는 유예가 끝날 때까지 새로 가입할 수 없다.
 */
public sealed interface SignInResult {

    record SignedIn(User user, IssuedTokens tokens) implements SignInResult {}

    record SignupRequired(String signupToken, VerifiedIdentity identity) implements SignInResult {}

    record RestoreAvailable(String restoreToken, Instant restorableUntil) implements SignInResult {}
}
