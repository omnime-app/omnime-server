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
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import com.jaeychoi.omnime.domain.user.auth.model.AccessToken;
import com.nimbusds.jose.jwk.source.ImmutableSecret;

class JwtTokenIssuerTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final Duration TTL = Duration.ofMinutes(30);
    private static final SecretKey KEY = key("omnime-test-secret-key-32-bytes!");

    private final JwtTokenIssuer issuer = issuerWith(KEY);
    private final NimbusJwtDecoder decoder = decoderWith(KEY, NOW);

    @Test
    void issuesAccessTokenCarryingUserIdAndExpiry() {
        UUID userId = UUID.randomUUID();

        AccessToken token = issuer.issueAccessToken(userId);
        Jwt decoded = decoder.decode(token.value());

        assertThat(decoded.getSubject()).isEqualTo(userId.toString());
        assertThat(decoded.getClaimAsString("iss")).isEqualTo("omnime");
        assertThat(decoded.getExpiresAt()).isEqualTo(NOW.plus(TTL));
        assertThat(token.expiresAt()).isEqualTo(decoded.getExpiresAt());
    }

    @Test
    void rejectsTokenSignedWithAnotherKey() {
        AccessToken forged = issuerWith(key("another-secret-key-of-32-bytes!!")).issueAccessToken(UUID.randomUUID());

        assertThatThrownBy(() -> decoder.decode(forged.value())).isInstanceOf(JwtException.class);
    }

    @Test
    void tokenIsRejectedOnceTtlHasPassed() {
        AccessToken token = issuer.issueAccessToken(UUID.randomUUID());

        NimbusJwtDecoder afterExpiry = decoderWith(KEY, NOW.plus(TTL).plusSeconds(120));

        assertThatThrownBy(() -> afterExpiry.decode(token.value())).isInstanceOf(JwtException.class);
    }

    @Test
    void marksTokenWithAccessAudience() {
        AccessToken token = issuer.issueAccessToken(UUID.randomUUID());

        assertThat(decoder.decode(token.value()).getAudience()).containsExactly(JwtTokenIssuer.AUDIENCE);
    }

    private static SecretKey key(String secret) {
        return new SecretKeySpec(secret.getBytes(), "HmacSHA256");
    }

    private static JwtTokenIssuer issuerWith(SecretKey key) {
        return new JwtTokenIssuer(
                new NimbusJwtEncoder(new ImmutableSecret<>(key)), "omnime", TTL, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static NimbusJwtDecoder decoderWith(SecretKey key, Instant at) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        JwtTimestampValidator timestamps = new JwtTimestampValidator(Duration.ZERO);
        timestamps.setClock(Clock.fixed(at, ZoneOffset.UTC));
        decoder.setJwtValidator(timestamps);
        return decoder;
    }
}
