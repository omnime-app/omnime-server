package com.jaeychoi.omnime.infrastructure.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import com.jaeychoi.omnime.domain.user.auth.exception.InvalidSignupTokenException;
import com.jaeychoi.omnime.domain.user.auth.model.AccessToken;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;
import com.jaeychoi.omnime.domain.user.auth.model.VerifiedIdentity;
import com.nimbusds.jose.jwk.source.ImmutableSecret;

class JwtSignupTokenServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final Duration TTL = Duration.ofMinutes(10);
    private static final SecretKey KEY = new SecretKeySpec("omnime-test-secret-key-32-bytes!".getBytes(), "HmacSHA256");
    private static final VerifiedIdentity IDENTITY =
            new VerifiedIdentity(SocialProvider.KAKAO, "kakao-sub-1", "a@example.com", true);

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final NimbusJwtEncoder encoder = new NimbusJwtEncoder(new ImmutableSecret<>(KEY));
    private final JwtSignupTokenService signupTokens =
            new JwtSignupTokenService(encoder, decoderAt(NOW), "omnime", TTL, clock);

    @Test
    void roundTripsTheVerifiedIdentity() {
        VerifiedIdentity restored = signupTokens.verify(signupTokens.issue(IDENTITY));

        assertThat(restored).isEqualTo(IDENTITY);
    }

    @Test
    void rejectsAnAccessTokenPresentedAsASignupToken() {
        // 같은 키로 서명하므로 aud 검사가 없으면 액세스 토큰이 가입 토큰 자리에 들어갈 수 있다.
        AccessToken accessToken = new JwtTokenIssuer(encoder, "omnime", Duration.ofMinutes(30), clock)
                .issueAccessToken(UUID.randomUUID());

        assertThatThrownBy(() -> signupTokens.verify(accessToken.value()))
                .isInstanceOf(InvalidSignupTokenException.class)
                .hasMessageContaining("Not a signup token");
    }

    @Test
    void signupTokenIsRejectedWhenPresentedAsABearerAccessToken() {
        // 반대 방향. 같은 키로 서명되므로 aud 검사가 없으면 가입 토큰으로 인증된 요청을 만들 수 있다.
        String signupToken = signupTokens.issue(IDENTITY);

        assertThatThrownBy(() -> SecurityConfiguration.decoderRequiringAudience(KEY, JwtTokenIssuer.AUDIENCE)
                        .decode(signupToken))
                .isInstanceOf(org.springframework.security.oauth2.jwt.JwtException.class);
    }

    @Test
    void rejectsSignupTokenSignedWithAnotherKey() {
        NimbusJwtEncoder foreign = new NimbusJwtEncoder(
                new ImmutableSecret<>(new SecretKeySpec("another-secret-key-of-32-bytes!!".getBytes(), "HmacSHA256")));
        String forged = new JwtSignupTokenService(foreign, decoderAt(NOW), "omnime", TTL, clock).issue(IDENTITY);

        assertThatThrownBy(() -> signupTokens.verify(forged)).isInstanceOf(InvalidSignupTokenException.class);
    }

    @Test
    void rejectsSignupTokenAfterTtl() {
        String token = signupTokens.issue(IDENTITY);

        JwtSignupTokenService afterExpiry =
                new JwtSignupTokenService(encoder, decoderAt(NOW.plus(TTL).plusSeconds(120)), "omnime", TTL, clock);

        assertThatThrownBy(() -> afterExpiry.verify(token)).isInstanceOf(InvalidSignupTokenException.class);
    }

    private static NimbusJwtDecoder decoderAt(Instant at) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(KEY)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        JwtTimestampValidator timestamps = new JwtTimestampValidator(Duration.ZERO);
        timestamps.setClock(Clock.fixed(at, ZoneOffset.UTC));
        decoder.setJwtValidator(timestamps);
        return decoder;
    }
}
