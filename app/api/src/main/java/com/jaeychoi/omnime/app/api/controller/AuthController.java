package com.jaeychoi.omnime.app.api.controller;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.domain.user.IssuedTokens;
import com.jaeychoi.omnime.domain.user.RefreshAccessToken;
import com.jaeychoi.omnime.domain.user.SignInResult;
import com.jaeychoi.omnime.domain.user.SignInWithSocialIdToken;
import com.jaeychoi.omnime.domain.user.SignUpWithSignupToken;
import com.jaeychoi.omnime.domain.user.SocialProvider;

import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;

@SecurityRequirements // 인증 없이 호출한다
@RestController
@RequestMapping("/v1/auth")
public class AuthController {

    private static final String TOKEN_TYPE = "Bearer";

    private final SignInWithSocialIdToken signIn;
    private final SignUpWithSignupToken signUp;
    private final RefreshAccessToken refreshTokens;

    public AuthController(
            SignInWithSocialIdToken signIn, SignUpWithSignupToken signUp, RefreshAccessToken refreshTokens) {
        this.signIn = signIn;
        this.signUp = signUp;
        this.refreshTokens = refreshTokens;
    }

    /** 기존 회원이면 200과 토큰, 계정이 없으면 202와 가입 토큰. */
    @ApiResponse(
            responseCode = "200",
            description = "기존 회원 로그인",
            content = @Content(schema = @Schema(implementation = TokenResponse.class)))
    @ApiResponse(
            responseCode = "202",
            description = "계정 없음. 온보딩을 거쳐 sign-up 으로 돌아온다",
            content = @Content(schema = @Schema(implementation = SignupRequiredResponse.class)))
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
        SignInResult.SignedIn signedIn = signUp.signUp(request.signupToken(), ZoneId.of(request.timezone()));

        return ResponseEntity.status(HttpStatus.CREATED).body(TokenResponse.from(signedIn));
    }

    /** 리프레시 토큰을 회전시킨다. 이미 쓰인 토큰이 오면 그 세션 전체가 폐기된다. */
    @PostMapping("/refresh")
    public ResponseEntity<TokenResponse> refresh(@Valid @RequestBody RefreshRequest request) {
        return ResponseEntity.ok(TokenResponse.from(refreshTokens.refresh(request.refreshToken())));
    }

    @PostMapping("/sign-out")
    public ResponseEntity<Void> signOut(@Valid @RequestBody RefreshRequest request) {
        refreshTokens.signOut(request.refreshToken());
        return ResponseEntity.noContent().build();
    }

    public record SignInRequest(@NotNull SocialProvider provider, @NotBlank String idToken) {}

    public record RefreshRequest(@NotBlank String refreshToken) {}

    public record SignUpRequest(@NotBlank String signupToken, @NotBlank String timezone) {}

    public record TokenResponse(String accessToken, String refreshToken, String tokenType, long expiresIn) {

        static TokenResponse from(SignInResult.SignedIn signedIn) {
            return from(signedIn.tokens());
        }

        static TokenResponse from(IssuedTokens tokens) {
            long expiresIn = Duration.between(
                            Instant.now(), tokens.accessToken().expiresAt())
                    .toSeconds();
            return new TokenResponse(
                    tokens.accessToken().value(), tokens.refreshToken().value(), TOKEN_TYPE, expiresIn);
        }
    }

    /** 소셜 인증은 끝났지만 계정이 없다. 앱은 온보딩을 거쳐 sign-up으로 돌아온다. */
    public record SignupRequiredResponse(String signupToken) {}
}
