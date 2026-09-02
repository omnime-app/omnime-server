package com.jaeychoi.omnime.infrastructure.security;

import java.time.Duration;

import org.springframework.http.ResponseCookie;

/**
 * 관리자 세션을 담는 쿠키. 토큰을 JSON 본문으로 내려 자바스크립트가 들고 있게 하지 않는다.
 *
 * <p><b>왜 쿠키인가.</b> 콘솔과 API가 같은 오리진(nginx가 {@code /admin}과 {@code /admin/v1}을 같은
 * 호스트에 놓는다)이므로 브라우저가 알아서 실어 보낸다. 그러면 콘솔 코드에 토큰이 존재하지 않고,
 * 새로고침해도 세션이 살아 있다 — 관리 콘솔에서 새로고침은 상시 동작이라 여기서 로그아웃되면
 * 쓸 수 없는 화면이 된다.
 *
 * <p><b>왜 httpOnly인가.</b> XSS가 나면 그 페이지에서 인증된 요청을 보내는 것은 어차피 막을 수
 * 없다. 막을 수 있는 것은 토큰이 <b>페이지 밖으로 나가는 것</b>이다 — 나가면 세션이 끝난 뒤에도
 * 남의 손에서 8시간 동안 살아 있다.
 *
 * <p><b>Path가 {@code /admin}인 이유.</b> 콘솔과 관리 API에만 실리고 사용자 API({@code /v1/**})에는
 * 실리지 않는다. 사용자 요청에 관리자 세션이 함께 나가는 일이 구조적으로 없다.
 *
 * <p><b>SameSite=Strict인 이유.</b> 다른 사이트에서 시작된 요청에는 이 쿠키가 아예 실리지 않으므로
 * CSRF 토큰 없이도 위조 요청이 인증되지 않는다.
 */
public final class AdminSessionCookie {

    public static final String NAME = "omnime_admin_session";

    private static final String PATH = "/admin";

    private final boolean secure;

    /**
     * @param secure 운영에서는 항상 {@code true}다. 로컬 http 개발에서만 끈다 — {@code Secure} 쿠키는
     *     평문 연결에 실리지 않아 로그인이 되지 않는다.
     */
    public AdminSessionCookie(boolean secure) {
        this.secure = secure;
    }

    public ResponseCookie issue(String token, Duration ttl) {
        return base(token).maxAge(ttl).build();
    }

    /** 로그아웃. 같은 이름·경로로 즉시 만료시켜야 브라우저가 지운다. */
    public ResponseCookie clear() {
        return base("").maxAge(Duration.ZERO).build();
    }

    private ResponseCookie.ResponseCookieBuilder base(String value) {
        return ResponseCookie.from(NAME, value)
                .httpOnly(true)
                .secure(secure)
                .sameSite("Strict")
                .path(PATH);
    }
}
