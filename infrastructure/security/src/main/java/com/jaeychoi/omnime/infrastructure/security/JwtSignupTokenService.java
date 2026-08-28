package com.jaeychoi.omnime.infrastructure.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;

import com.jaeychoi.omnime.domain.user.InvalidSignupTokenException;
import com.jaeychoi.omnime.domain.user.SignupTokenService;
import com.jaeychoi.omnime.domain.user.SocialProvider;
import com.jaeychoi.omnime.domain.user.VerifiedIdentity;

/**
 * 검증된 소셜 신원을 우리 서명으로 봉인한 단기 토큰.
 *
 * <p>액세스 토큰과 같은 키로 서명하므로 {@code aud}로 용도를 구분한다. 이 검사가 없으면 가입
 * 토큰을 액세스 토큰 자리에 끼워 넣을 수 있다.
 */
final class JwtSignupTokenService implements SignupTokenService {

    static final String AUDIENCE = "signup";

    private final JwtEncoder encoder;
    private final org.springframework.security.oauth2.jwt.JwtDecoder decoder;
    private final String issuer;
    private final Duration ttl;
    private final Clock clock;

    JwtSignupTokenService(
            JwtEncoder encoder,
            org.springframework.security.oauth2.jwt.JwtDecoder decoder,
            String issuer,
            Duration ttl,
            Clock clock) {
        this.encoder = encoder;
        this.decoder = decoder;
        this.issuer = issuer;
        this.ttl = ttl;
        this.clock = clock;
    }

    @Override
    public String issue(VerifiedIdentity identity) {
        Instant issuedAt = clock.instant();

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .audience(java.util.List.of(AUDIENCE))
                .subject(identity.subject())
                .claim("provider", identity.provider().name())
                .claim("email", identity.email())
                .claim("email_verified", identity.emailVerified())
                .issuedAt(issuedAt)
                .expiresAt(issuedAt.plus(ttl))
                .build();

        return encoder.encode(JwtEncoderParameters.from(
                        JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    @Override
    public VerifiedIdentity verify(String signupToken) {
        org.springframework.security.oauth2.jwt.Jwt jwt;
        try {
            jwt = decoder.decode(signupToken);
        } catch (JwtException e) {
            throw new InvalidSignupTokenException("Signup token is invalid", e);
        }

        // 액세스 토큰에는 aud가 access 하나뿐이다. null 가능성까지 막는다.
        if (jwt.getAudience() == null || !jwt.getAudience().contains(AUDIENCE)) {
            throw new InvalidSignupTokenException("Not a signup token");
        }

        String provider = jwt.getClaimAsString("provider");
        if (provider == null) {
            throw new InvalidSignupTokenException("Signup token has no provider claim");
        }

        return new VerifiedIdentity(
                SocialProvider.valueOf(provider),
                jwt.getSubject(),
                jwt.getClaimAsString("email"),
                Boolean.TRUE.equals(jwt.getClaim("email_verified")));
    }
}
