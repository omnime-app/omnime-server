package com.jaeychoi.omnime.infrastructure.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.user.auth.exception.InvalidSocialIdTokenException;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;
import com.jaeychoi.omnime.domain.user.auth.model.VerifiedIdentity;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

class OidcIdTokenVerifierTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final String ISSUER = "https://kauth.kakao.com";
    private static final String AUDIENCE = "omnime-ios-client";

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    @Test
    void verifiesTokenSignedWithAJwkThatHasNoAlgField() throws Exception {
        // JWK에 alg가 없어도 검증되어야 한다. 알고리즘 매칭 기반 선택기라면 여기서 탈락한다.
        RSAKey signing = generateKey("key-without-alg", false);
        Fixture fixture = fixtureWith(new JWKSet(signing.toPublicJWK()));

        String idToken = sign(signing, claims().build());

        VerifiedIdentity identity = fixture.verifier.verify(SocialProvider.KAKAO, idToken);

        assertThat(identity.provider()).isEqualTo(SocialProvider.KAKAO);
        assertThat(identity.subject()).isEqualTo("kakao-subject-1");
        assertThat(fixture.fetches).hasValue(1);
    }

    @Test
    void treatsUnknownKidAsRotationAndRefreshesOnce() throws Exception {
        RSAKey stale = generateKey("old-key", true);
        RSAKey rotated = generateKey("new-key", true);

        // 캐시에는 옛 키만 있고, 갱신하면 새 키가 온다.
        Fixture fixture = fixtureWith(new JWKSet(stale.toPublicJWK()), new JWKSet(rotated.toPublicJWK()));

        String idToken = sign(rotated, claims().build());

        VerifiedIdentity identity = fixture.verifier.verify(SocialProvider.KAKAO, idToken);

        assertThat(identity.subject()).isEqualTo("kakao-subject-1");
        assertThat(fixture.fetches).hasValue(2);
    }

    @Test
    void doesNotRefreshAgainWithinMinimumInterval() throws Exception {
        RSAKey known = generateKey("known", true);
        RSAKey foreign = generateKey("unknown-kid", true);
        Fixture fixture = fixtureWith(new JWKSet(known.toPublicJWK()));

        String idToken = sign(foreign, claims().build());

        assertThatThrownBy(() -> fixture.verifier.verify(SocialProvider.KAKAO, idToken))
                .isInstanceOf(InvalidSocialIdTokenException.class);
        assertThatThrownBy(() -> fixture.verifier.verify(SocialProvider.KAKAO, idToken))
                .isInstanceOf(InvalidSocialIdTokenException.class);

        // 첫 호출: 최초 조회 + 강제 갱신 = 2회. 두 번째 호출은 최소 간격에 걸려 갱신하지 않는다.
        assertThat(fixture.fetches).hasValue(3);
    }

    @Test
    void rejectsWrongIssuer() throws Exception {
        RSAKey signing = generateKey("k", true);
        Fixture fixture = fixtureWith(new JWKSet(signing.toPublicJWK()));

        String idToken =
                sign(signing, claims().issuer("https://evil.example.com").build());

        assertThatThrownBy(() -> fixture.verifier.verify(SocialProvider.KAKAO, idToken))
                .isInstanceOf(InvalidSocialIdTokenException.class)
                .hasMessageContaining("unexpected iss");
    }

    @Test
    void rejectsAudienceOutsideAllowList() throws Exception {
        RSAKey signing = generateKey("k", true);
        Fixture fixture = fixtureWith(new JWKSet(signing.toPublicJWK()));

        String idToken = sign(signing, claims().audience("someone-elses-client").build());

        assertThatThrownBy(() -> fixture.verifier.verify(SocialProvider.KAKAO, idToken))
                .isInstanceOf(InvalidSocialIdTokenException.class)
                .hasMessageContaining("aud is not in the allow list");
    }

    @Test
    void rejectsExpiredToken() throws Exception {
        RSAKey signing = generateKey("k", true);
        Fixture fixture = fixtureWith(new JWKSet(signing.toPublicJWK()));

        String idToken = sign(
                signing,
                claims().expirationTime(Date.from(NOW.minus(Duration.ofMinutes(10))))
                        .build());

        assertThatThrownBy(() -> fixture.verifier.verify(SocialProvider.KAKAO, idToken))
                .isInstanceOf(InvalidSocialIdTokenException.class)
                .hasMessageContaining("expired");
    }

    @Test
    void rejectsTokenSignedByAnotherKeyUnderAKnownKid() throws Exception {
        RSAKey published = generateKey("shared-kid", true);
        RSAKey attacker = generateKey("shared-kid", true);
        Fixture fixture = fixtureWith(new JWKSet(published.toPublicJWK()));

        String idToken = sign(attacker, claims().build());

        assertThatThrownBy(() -> fixture.verifier.verify(SocialProvider.KAKAO, idToken))
                .isInstanceOf(InvalidSocialIdTokenException.class)
                .hasMessageContaining("signature is invalid");
    }

    @Test
    void readsAppleStyleStringEmailVerified() throws Exception {
        RSAKey signing = generateKey("k", true);
        Fixture fixture = fixtureWith(new JWKSet(signing.toPublicJWK()));

        String idToken = sign(
                signing,
                claims().claim("email", "a@example.com")
                        .claim("email_verified", "true")
                        .build());

        VerifiedIdentity identity = fixture.verifier.verify(SocialProvider.KAKAO, idToken);

        assertThat(identity.email()).isEqualTo("a@example.com");
        assertThat(identity.emailVerified()).isTrue();
    }

    private JWTClaimsSet.Builder claims() {
        return new JWTClaimsSet.Builder()
                .issuer(ISSUER)
                .subject("kakao-subject-1")
                .audience(AUDIENCE)
                .issueTime(Date.from(NOW))
                .expirationTime(Date.from(NOW.plus(Duration.ofMinutes(10))));
    }

    private static RSAKey generateKey(String keyId, boolean withAlg) throws Exception {
        RSAKeyGenerator generator = new RSAKeyGenerator(2048);
        generator.keyID(keyId);
        if (withAlg) {
            generator.algorithm(JWSAlgorithm.RS256);
        }
        return generator.generate();
    }

    private static String sign(RSAKey key, JWTClaimsSet claims) throws Exception {
        SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(), claims);
        jwt.sign(new RSASSASigner(key));
        return jwt.serialize();
    }

    private Fixture fixtureWith(JWKSet... responses) {
        SocialProperties properties = new SocialProperties(
                Map.of(
                        "kakao",
                        new SocialProperties.Provider(
                                ISSUER, URI.create(ISSUER + "/.well-known/jwks.json"), List.of(AUDIENCE))),
                new SocialProperties.JwkCache(Duration.ofHours(6), Duration.ofMinutes(1)),
                Duration.ofSeconds(60));

        AtomicInteger fetches = new AtomicInteger();
        JwkSetFetcher fetcher = uri -> {
            int index = Math.min(fetches.getAndIncrement(), responses.length - 1);
            return responses[index];
        };

        // 캐시 프록시 없이 동작을 검증한다. get()이 매번 fetch하므로 evict 호출 수가 fetch 수로 드러난다.
        JwkSetCache cache = new JwkSetCache(fetcher, properties, clock);
        return new Fixture(new OidcIdTokenVerifier(cache, properties, clock), fetches);
    }

    private record Fixture(OidcIdTokenVerifier verifier, AtomicInteger fetches) {}
}
