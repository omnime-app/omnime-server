package com.jaeychoi.omnime.infrastructure.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;

import com.jaeychoi.omnime.domain.user.auth.exception.InvalidRestoreTokenException;
import com.jaeychoi.omnime.domain.user.auth.port.RestoreTokenService;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 탈퇴 계정 복구 토큰. 가입 토큰과 같은 키로 서명하되 {@code aud}로 갈라, 가입 토큰 자리에서 쓰이거나
 * 그 반대가 되지 않게 한다.
 *
 * <p>담는 것은 사용자 id 하나다. 복구는 이미 있는 계정을 되살리는 일이라 소셜 신원을 다시 실어 나를
 * 이유가 없다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JwtRestoreTokenService implements RestoreTokenService {

    static final String AUDIENCE = "restore";

    private final JwtEncoder encoder;
    private final JwtDecoder decoder;
    private final String issuer;
    private final Duration ttl;
    private final Clock clock;

    @Override
    public String issue(UUID userId) {
        Instant issuedAt = clock.instant();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .audience(List.of(AUDIENCE))
                .subject(userId.toString())
                .issuedAt(issuedAt)
                .expiresAt(issuedAt.plus(ttl))
                .build();
        return encoder.encode(JwtEncoderParameters.from(
                        JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    @Override
    public UUID verify(String restoreToken) {
        Jwt jwt;
        try {
            jwt = decoder.decode(restoreToken);
        } catch (JwtException e) {
            throw new InvalidRestoreTokenException("Restore token is invalid", e);
        }
        if (jwt.getAudience() == null || !jwt.getAudience().contains(AUDIENCE)) {
            throw new InvalidRestoreTokenException("Not a restore token");
        }
        String subject = jwt.getSubject();
        if (subject == null) {
            throw new InvalidRestoreTokenException("Restore token has no subject");
        }
        try {
            return UUID.fromString(subject);
        } catch (IllegalArgumentException e) {
            throw new InvalidRestoreTokenException("Restore token subject is not a user id", e);
        }
    }
}
