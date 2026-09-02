package com.jaeychoi.omnime.app.api.controller;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.AdminAuthApiSpec;
import com.jaeychoi.omnime.domain.admin.Admin;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AdminSession;
import com.jaeychoi.omnime.domain.admin.AuthorizeAdminAccess;
import com.jaeychoi.omnime.domain.admin.SignInAdmin;
import com.jaeychoi.omnime.infrastructure.security.AdminSessionCookie;

import lombok.RequiredArgsConstructor;

/**
 * 관리 콘솔 로그인. {@code AdminSecurityConfiguration}의 {@code /admin/v1/auth/**}만 열려 있고,
 * 나머지 {@code /admin/**}는 {@code aud=admin} 토큰을 요구한다.
 *
 * <p><b>토큰을 본문으로 내려보내지 않는다.</b> 세션은 httpOnly 쿠키로만 오간다 — 본문에 실으면
 * 콘솔의 자바스크립트가 토큰을 들고 있어야 하고, 그 순간 XSS 하나로 8시간짜리 관리자 권한이
 * 페이지 밖으로 나간다. 응답에는 화면을 그리는 데 필요한 것(누구인지, 언제까지인지)만 담는다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/admin/v1/auth")
public class AdminAuthController implements AdminAuthApiSpec {

    private final SignInAdmin signInAdmin;
    private final AuthorizeAdminAccess authorize;
    private final AdminSessionCookie sessionCookie;

    @Override
    @PostMapping("/sign-in")
    public ResponseEntity<AdminSessionResponse> signIn(
            @Valid @RequestBody AdminSignInRequest request, HttpServletRequest httpRequest) {
        AdminSession session = signInAdmin.signIn(request.email(), request.password(), ClientIp.of(httpRequest));

        Duration ttl = Duration.between(Instant.now(), session.token().expiresAt());
        ResponseCookie cookie = sessionCookie.issue(session.token().value(), ttl);

        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                .body(AdminSessionResponse.from(session));
    }

    /**
     * 로그아웃. 서버에 지울 상태가 없으므로(리프레시 토큰을 두지 않는다) 하는 일은 쿠키를 걷는 것뿐이다.
     * 그래도 엔드포인트를 두는 이유는, 쿠키가 httpOnly라 콘솔이 스스로 지울 수 없기 때문이다.
     */
    @Override
    @PostMapping("/sign-out")
    public ResponseEntity<Void> signOut() {
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, sessionCookie.clear().toString())
                .build();
    }

    /**
     * 지금 누구로 로그인해 있는지. <b>쿠키가 httpOnly라 콘솔은 새로고침 뒤에 자기가 누구인지도, 어떤
     * 등급인지도 알 방법이 없다</b> — 물어보는 것이 유일한 길이라 엔드포인트를 둔다.
     *
     * <p>등급을 요구하지 않는다. 인증만 통과하면 자기 자신을 말해 주는 것이라 막을 이유가 없다.
     *
     * <p><b>여기서도 계정을 다시 읽는다.</b> 토큰에 실린 등급을 그대로 돌려주면, 강등된 관리자의
     * 콘솔이 최대 8시간 동안 예전 등급의 화면을 그린다 — 화면의 숨김은 방어가 아니지만, 할 수 없는
     * 일을 눌러 보게 두는 것도 좋지 않다.
     */
    @Override
    @GetMapping("/session")
    public AdminSessionResponse session(@AuthenticationPrincipal Jwt token) {
        // 정지된 계정은 여기서도 막힌다. 자기 자신을 말해 주는 자리라 등급은 가장 낮은 것만
        // 요구하지만, 정지를 통과시키면 콘솔이 못 쓰는 계정으로 화면을 그린다.
        Admin admin = authorize.require(UUID.fromString(token.getSubject()), AdminRole.VIEWER);
        return new AdminSessionResponse(admin.email(), admin.role(), token.getExpiresAt());
    }

    /**
     * 감사 로그에 남길 주소. nginx가 앞에 있으므로 {@code X-Forwarded-For}의 <b>첫 번째</b> 값이
     * 원 클라이언트다. 이 헤더는 위조될 수 있어 인증 근거로는 쓰지 않고 기록에만 쓴다.
     */
    public record AdminSignInRequest(@Email @NotBlank String email, @NotBlank String password) {}

    /** 세션 값은 쿠키에 있다. 여기에는 화면이 필요로 하는 것만 담긴다. */
    public record AdminSessionResponse(String email, AdminRole role, Instant expiresAt) {

        static AdminSessionResponse from(AdminSession session) {
            return new AdminSessionResponse(
                    session.admin().email(),
                    session.admin().role(),
                    session.token().expiresAt());
        }
    }
}
