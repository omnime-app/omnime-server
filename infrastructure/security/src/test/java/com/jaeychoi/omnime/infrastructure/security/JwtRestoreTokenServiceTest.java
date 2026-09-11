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

import com.jaeychoi.omnime.domain.user.auth.exception.InvalidRestoreTokenException;
import com.jaeychoi.omnime.domain.user.auth.exception.InvalidSignupTokenException;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;
import com.jaeychoi.omnime.domain.user.auth.model.VerifiedIdentity;
import com.nimbusds.jose.jwk.source.ImmutableSecret;

class JwtRestoreTokenServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final Duration TTL = Duration.ofMinutes(10);
    private static final SecretKey KEY = new SecretKeySpec("omnime-test-secret-key-32-bytes!".getBytes(), "HmacSHA256");
    private static final UUID USER_ID = UUID.randomUUID();

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final NimbusJwtEncoder encoder = new NimbusJwtEncoder(new ImmutableSecret<>(KEY));
    private final JwtRestoreTokenService restoreTokens =
            new JwtRestoreTokenService(encoder, decoderAt(NOW), "omnime", TTL, clock);
    private final JwtSignupTokenService signupTokens =
            new JwtSignupTokenService(encoder, decoderAt(NOW), "omnime", TTL, clock);

    @Test
    void roundTripsTheUserId() {
        assertThat(restoreTokens.verify(restoreTokens.issue(USER_ID))).isEqualTo(USER_ID);
    }

    @Test
    void rejectsASignupTokenPresentedAsARestoreToken() {
        // 같은 키로 서명하므로 aud 검사가 없으면 가입 토큰이 복구 토큰 자리에 들어갈 수 있다.
        String signupToken =
                signupTokens.issue(new VerifiedIdentity(SocialProvider.KAKAO, "kakao-sub-1", "a@example.com", true));

        assertThatThrownBy(() -> restoreTokens.verify(signupToken))
                .isInstanceOf(InvalidRestoreTokenException.class)
                .hasMessageContaining("Not a restore token");
    }

    @Test
    void rejectsARestoreTokenPresentedAsASignupToken() {
        String restoreToken = restoreTokens.issue(USER_ID);

        assertThatThrownBy(() -> signupTokens.verify(restoreToken)).isInstanceOf(InvalidSignupTokenException.class);
    }

    @Test
    void rejectsARestoreTokenSignedWithAnotherKey() {
        NimbusJwtEncoder foreign = new NimbusJwtEncoder(
                new ImmutableSecret<>(new SecretKeySpec("another-secret-key-of-32-bytes!!".getBytes(), "HmacSHA256")));
        String forged = new JwtRestoreTokenService(foreign, decoderAt(NOW), "omnime", TTL, clock).issue(USER_ID);

        assertThatThrownBy(() -> restoreTokens.verify(forged)).isInstanceOf(InvalidRestoreTokenException.class);
    }

    @Test
    void rejectsARestoreTokenAfterTtl() {
        String token = restoreTokens.issue(USER_ID);

        JwtRestoreTokenService afterExpiry =
                new JwtRestoreTokenService(encoder, decoderAt(NOW.plus(TTL).plusSeconds(120)), "omnime", TTL, clock);

        assertThatThrownBy(() -> afterExpiry.verify(token)).isInstanceOf(InvalidRestoreTokenException.class);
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
