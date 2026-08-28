package com.jaeychoi.omnime.infrastructure.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

import com.jaeychoi.omnime.domain.user.AccessToken;
import com.jaeychoi.omnime.domain.user.TokenIssuer;

final class JwtTokenIssuer implements TokenIssuer {

    /** 가입 토큰과 같은 키로 서명되므로 용도를 aud로 구분한다. 없으면 서로 자리를 바꿔 쓸 수 있다. */
    static final String AUDIENCE = "access";

    private final JwtEncoder encoder;
    private final String issuer;
    private final Duration accessTokenTtl;
    private final Clock clock;

    JwtTokenIssuer(JwtEncoder encoder, String issuer, Duration accessTokenTtl, Clock clock) {
        this.encoder = encoder;
        this.issuer = issuer;
        this.accessTokenTtl = accessTokenTtl;
        this.clock = clock;
    }

    @Override
    public AccessToken issueAccessToken(UUID userId) {
        Instant issuedAt = clock.instant();
        Instant expiresAt = issuedAt.plus(accessTokenTtl);

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .audience(List.of(AUDIENCE))
                .subject(userId.toString())
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .build();

        String value = encoder.encode(JwtEncoderParameters.from(
                        JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();

        return new AccessToken(value, expiresAt);
    }
}
