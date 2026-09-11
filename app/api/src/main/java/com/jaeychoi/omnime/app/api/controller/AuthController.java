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

import com.jaeychoi.omnime.app.api.controller.spec.AuthApiSpec;
import com.jaeychoi.omnime.domain.user.auth.model.IssuedTokens;
import com.jaeychoi.omnime.domain.user.auth.model.SignInResult;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;
import com.jaeychoi.omnime.domain.user.auth.usecase.RefreshAccessToken;
import com.jaeychoi.omnime.domain.user.auth.usecase.RestoreWithdrawnUser;
import com.jaeychoi.omnime.domain.user.auth.usecase.SignInWithSocialIdToken;
import com.jaeychoi.omnime.domain.user.auth.usecase.SignUpWithSignupToken;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/auth")
public class AuthController implements AuthApiSpec {

    private static final String TOKEN_TYPE = "Bearer";

    private final SignInWithSocialIdToken signIn;
    private final SignUpWithSignupToken signUp;
    private final RefreshAccessToken refreshTokens;
    private final RestoreWithdrawnUser restoreWithdrawn;

    @Override
    @PostMapping("/sign-in")
    public SignInResponse signIn(@Valid @RequestBody SignInRequest request) {
        SignInResult result = signIn.signIn(request.provider(), request.idToken());

        return switch (result) {
            case SignInResult.SignedIn signedIn -> SignInResponse.signedIn(signedIn);
            case SignInResult.SignupRequired signupRequired -> SignInResponse.signupRequired(
                    signupRequired.signupToken());
            case SignInResult.RestoreAvailable restoreAvailable -> SignInResponse.restoreAvailable(restoreAvailable);
        };
    }

    @Override
    @PostMapping("/sign-up")
    public ResponseEntity<TokenResponse> signUp(@Valid @RequestBody SignUpRequest request) {
        SignInResult.SignedIn signedIn = signUp.signUp(request.signupToken(), ZoneId.of(request.timezone()));

        return ResponseEntity.status(HttpStatus.CREATED).body(TokenResponse.from(signedIn));
    }

    @Override
    @PostMapping("/restore")
    public ResponseEntity<TokenResponse> restore(@Valid @RequestBody RestoreRequest request) {
        return ResponseEntity.ok(TokenResponse.from(restoreWithdrawn.restore(request.restoreToken())));
    }

    @Override
    @PostMapping("/refresh")
    public ResponseEntity<TokenResponse> refresh(@Valid @RequestBody RefreshRequest request) {
        return ResponseEntity.ok(TokenResponse.from(refreshTokens.refresh(request.refreshToken())));
    }

    @Override
    @PostMapping("/sign-out")
    public ResponseEntity<Void> signOut(@Valid @RequestBody RefreshRequest request) {
        refreshTokens.signOut(request.refreshToken());
        return ResponseEntity.noContent().build();
    }

    public record SignInRequest(@NotNull SocialProvider provider, @NotBlank String idToken) {}

    public record RefreshRequest(@NotBlank String refreshToken) {}

    public record SignUpRequest(@NotBlank String signupToken, @NotBlank String timezone) {}

    public record RestoreRequest(@NotBlank String restoreToken) {}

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

    /**
     * 로그인 응답. 기존 회원이면 토큰이, 계정이 없으면 가입 토큰이, 탈퇴 유예 중이면 복구 토큰과 복구 기한이
     * 채워지고 나머지는 {@code null}이다.
     *
     * <p>결과를 상태 코드가 아니라 {@code result} 필드로 구분한다. 앱 클라이언트는 2xx를 하나의
     * 스키마로 디코딩하므로, 분기마다 응답 타입이 달라지면 디코딩 자체가 실패한다.
     */
    public record SignInResponse(
            SignInResultType result,
            String accessToken,
            String refreshToken,
            String tokenType,
            Long expiresIn,
            String signupToken,
            String restoreToken,
            Instant restorableUntil) {

        static SignInResponse signedIn(SignInResult.SignedIn signedIn) {
            TokenResponse tokens = TokenResponse.from(signedIn);
            return new SignInResponse(
                    SignInResultType.SIGNED_IN,
                    tokens.accessToken(),
                    tokens.refreshToken(),
                    tokens.tokenType(),
                    tokens.expiresIn(),
                    null,
                    null,
                    null);
        }

        /** 소셜 인증은 끝났지만 계정이 없다. 앱은 온보딩을 거쳐 sign-up으로 돌아온다. */
        static SignInResponse signupRequired(String signupToken) {
            return new SignInResponse(
                    SignInResultType.SIGNUP_REQUIRED, null, null, null, null, signupToken, null, null);
        }

        /** 탈퇴 유예 중인 계정이다. 앱은 복구할지 묻고, 복구하면 restore로 돌아온다. */
        static SignInResponse restoreAvailable(SignInResult.RestoreAvailable restoreAvailable) {
            return new SignInResponse(
                    SignInResultType.RESTORE_AVAILABLE,
                    null,
                    null,
                    null,
                    null,
                    null,
                    restoreAvailable.restoreToken(),
                    restoreAvailable.restorableUntil());
        }
    }

    public enum SignInResultType {
        SIGNED_IN,
        SIGNUP_REQUIRED,
        RESTORE_AVAILABLE
    }
}
