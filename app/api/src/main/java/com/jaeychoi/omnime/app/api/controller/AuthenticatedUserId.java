package com.jaeychoi.omnime.app.api.controller;

import java.util.UUID;

import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.domain.user.auth.exception.InvalidAccessTokenSubjectException;

/**
 * 액세스 토큰이 가리키는 사용자.
 *
 * <p>{@code sub}은 우리가 넣은 사용자 UUID다. {@code aud=access} 검사를 통과했으므로 여기 오는 토큰은
 * 우리가 발급한 액세스 토큰뿐이지만, 형식이 어긋나면 500이 아니라 인증 실패로 다룬다 — 어긋난 것은
 * 우리 상태가 아니라 제시된 자격 증명이다.
 *
 * <p>한 곳에 모아 두는 이유는 그 규칙을 열여섯 벌로 적어 두면 지켜지지 않기 때문이다. 실제로 그랬다 —
 * 컨트롤러마다 같은 주석과 같은 코드가 있었지만 던지는 것은 {@link IllegalStateException}이라 모든
 * 엔드포인트가 500으로 답했다. 컨트롤러가 하나 늘 때 같은 실수를 다시 하지 않도록 자리를 하나로 둔다.
 */
public final class AuthenticatedUserId {

    private AuthenticatedUserId() {}

    public static UUID of(Jwt accessToken) {
        try {
            return UUID.fromString(accessToken.getSubject());
        } catch (IllegalArgumentException e) {
            // sub 원문은 남기지 않는다. 토큰에 실려 온 값이다.
            throw new InvalidAccessTokenSubjectException("Access token subject is not a user id", e);
        }
    }
}
