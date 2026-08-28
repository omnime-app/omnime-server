package com.jaeychoi.omnime.infrastructure.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

import com.jaeychoi.omnime.domain.user.AccessToken;
import com.jaeychoi.omnime.domain.user.TokenIssuer;

final class JwtTokenIssuer implements TokenIssuer {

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
