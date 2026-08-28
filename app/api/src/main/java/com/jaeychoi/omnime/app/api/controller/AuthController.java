package com.jaeychoi.omnime.app.api.controller;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.domain.user.SignInResult;
import com.jaeychoi.omnime.domain.user.SignInWithSocialIdToken;
import com.jaeychoi.omnime.domain.user.SignUpWithSignupToken;
import com.jaeychoi.omnime.domain.user.SocialProvider;

@RestController
@RequestMapping("/v1/auth")
public class AuthController {

    private static final String TOKEN_TYPE = "Bearer";

    private final SignInWithSocialIdToken signIn;
    private final SignUpWithSignupToken signUp;

    public AuthController(SignInWithSocialIdToken signIn, SignUpWithSignupToken signUp) {
        this.signIn = signIn;
        this.signUp = signUp;
    }

    /** 기존 회원이면 200과 토큰, 계정이 없으면 202와 가입 토큰. */
    @PostMapping("/sign-in")
    public ResponseEntity<?> signIn(@Valid @RequestBody SignInRequest request) {
        SignInResult result = signIn.signIn(request.provider(), request.idToken());

        return switch (result) {
            case SignInResult.SignedIn signedIn -> ResponseEntity.ok(TokenResponse.from(signedIn));
            case SignInResult.SignupRequired signupRequired -> ResponseEntity.accepted()
                    .body(new SignupRequiredResponse(signupRequired.signupToken()));
        };
    }

    @PostMapping("/sign-up")
    public ResponseEntity<TokenResponse> signUp(@Valid @RequestBody SignUpRequest request) {
        SignInResult.SignedIn signedIn =
                signUp.signUp(request.signupToken(), request.nickname(), ZoneId.of(request.timezone()));

        return ResponseEntity.status(HttpStatus.CREATED).body(TokenResponse.from(signedIn));
    }

    public record SignInRequest(@NotNull SocialProvider provider, @NotBlank String idToken) {}

    public record SignUpRequest(
            @NotBlank String signupToken, @NotBlank @Size(max = 50) String nickname, @NotBlank String timezone) {}

    public record TokenResponse(String accessToken, String tokenType, long expiresIn) {

        static TokenResponse from(SignInResult.SignedIn signedIn) {
            long expiresIn = Duration.between(
                            Instant.now(), signedIn.accessToken().expiresAt())
                    .toSeconds();
            return new TokenResponse(signedIn.accessToken().value(), TOKEN_TYPE, expiresIn);
        }
    }

    /** 소셜 인증은 끝났지만 계정이 없다. 앱은 온보딩을 거쳐 sign-up으로 돌아온다. */
    public record SignupRequiredResponse(String signupToken) {}
}
