package com.jaeychoi.omnime.app.api.controller;

import java.time.Duration;
import java.time.Instant;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.AdminAuthApiSpec;
import com.jaeychoi.omnime.domain.admin.AdminAccessToken;
import com.jaeychoi.omnime.domain.admin.SignInAdmin;

import lombok.RequiredArgsConstructor;

/**
 * 관리 콘솔 로그인. {@code AdminSecurityConfiguration}의 {@code /admin/v1/auth/sign-in}만 열려 있고,
 * 나머지 {@code /admin/**}는 {@code aud=admin} 토큰을 요구한다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/admin/v1/auth")
public class AdminAuthController implements AdminAuthApiSpec {

    private static final String TOKEN_TYPE = "Bearer";

    private final SignInAdmin signInAdmin;

    @Override
    @PostMapping("/sign-in")
    public AdminTokenResponse signIn(@Valid @RequestBody AdminSignInRequest request, HttpServletRequest httpRequest) {
        AdminAccessToken token = signInAdmin.signIn(request.email(), request.password(), clientIp(httpRequest));
        return AdminTokenResponse.from(token);
    }

    /**
     * 감사 로그에 남길 주소. nginx가 앞에 있으므로 {@code X-Forwarded-For}의 <b>첫 번째</b> 값이
     * 원 클라이언트다. 이 헤더는 위조될 수 있어 인증 근거로는 쓰지 않고 기록에만 쓴다.
     */
    private static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded == null || forwarded.isBlank()) {
            return request.getRemoteAddr();
        }
        String first = forwarded.split(",")[0].strip();
        // 컬럼이 45자다. 넘치면 저장에서 터지느니 잘라서 남긴다.
        return first.length() > 45 ? first.substring(0, 45) : first;
    }

    public record AdminSignInRequest(@Email @NotBlank String email, @NotBlank String password) {}

    public record AdminTokenResponse(String accessToken, String tokenType, long expiresIn, Instant expiresAt) {

        static AdminTokenResponse from(AdminAccessToken token) {
            return new AdminTokenResponse(
                    token.value(),
                    TOKEN_TYPE,
                    Duration.between(Instant.now(), token.expiresAt()).toSeconds(),
                    token.expiresAt());
        }
    }
}
