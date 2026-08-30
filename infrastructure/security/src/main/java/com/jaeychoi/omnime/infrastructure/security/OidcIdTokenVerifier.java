package com.jaeychoi.omnime.infrastructure.security;

import java.text.ParseException;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.List;

import com.jaeychoi.omnime.domain.user.auth.exception.InvalidSocialIdTokenException;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;
import com.jaeychoi.omnime.domain.user.auth.model.VerifiedIdentity;
import com.jaeychoi.omnime.domain.user.auth.port.SocialIdTokenVerifier;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 제공자 공개키로 id_token 서명과 클레임을 검증한다.
 *
 * <p>Nimbus의 {@code JWSVerificationKeySelector}를 쓰지 않고 kid로 직접 고른다. 공개키 캐시와
 * 로테이션 갱신 정책을 우리가 소유하기 위해서고, JWK에 {@code alg}가 없어도 검증되어야 하기
 * 때문이다. 대신 헤더 알고리즘이 RS256인지를 여기서 명시적으로 강제한다.
 *
 * 캐시·키 로테이션 정책을 두 벌 갖지 않기 위해서다. 대신 {@link SocialProvider} enum은 건드리지
 * 않는다 — 거기에 Webex를 넣으면 Webex로 우리 서비스에 <b>가입</b>할 수 있게 되는데 그건 이 기능이
 * 요구하는 바가 아니다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class OidcIdTokenVerifier implements SocialIdTokenVerifier {

    private final JwkSetCache jwkSetCache;
    private final SocialProperties properties;
    private final Clock clock;

    @Override
    public VerifiedIdentity verify(SocialProvider provider, String idToken) {
        JWTClaimsSet claims = verifiedClaims(SocialProperties.keyOf(provider), idToken);
        return new VerifiedIdentity(provider, claims.getSubject(), stringClaim(claims, "email"), emailVerified(claims));
    }

    private JWTClaimsSet verifiedClaims(String providerKey, String idToken) {
        SocialProperties.Provider config = properties.provider(providerKey);
        SignedJWT jwt = parse(idToken);

        if (!JWSAlgorithm.RS256.equals(jwt.getHeader().getAlgorithm())) {
            throw new InvalidSocialIdTokenException(
                    "Unsupported signing algorithm: " + jwt.getHeader().getAlgorithm());
        }

        verifySignature(providerKey, jwt);
        JWTClaimsSet claims = claimsOf(jwt);
        verifyClaims(providerKey, config, claims);
        return claims;
    }

    private SignedJWT parse(String idToken) {
        try {
            return SignedJWT.parse(idToken);
        } catch (ParseException e) {
            throw new InvalidSocialIdTokenException("Failed to parse id_token", e);
        }
    }

    private void verifySignature(String providerKey, SignedJWT jwt) {
        String keyId = jwt.getHeader().getKeyID();
        RSAKey key = findKey(jwkSetCache.get(providerKey), keyId);

        // 모르는 kid면 키 로테이션으로 보고 1회 강제 갱신한다.
        if (key == null && jwkSetCache.allowForcedRefresh(providerKey)) {
            jwkSetCache.evict(providerKey);
            key = findKey(jwkSetCache.get(providerKey), keyId);
        }
        if (key == null) {
            throw new InvalidSocialIdTokenException(providerKey + " JWKS has no key for kid: " + keyId);
        }

        try {
            if (!jwt.verify(new RSASSAVerifier(key))) {
                throw new InvalidSocialIdTokenException(providerKey + " id_token signature is invalid");
            }
        } catch (JOSEException e) {
            throw new InvalidSocialIdTokenException(providerKey + " id_token signature could not be verified", e);
        }
    }

    private static RSAKey findKey(JWKSet jwkSet, String keyId) {
        if (keyId == null) {
            return null;
        }
        JWK jwk = jwkSet.getKeyByKeyId(keyId);
        return jwk instanceof RSAKey rsaKey ? rsaKey : null;
    }

    private JWTClaimsSet claimsOf(SignedJWT jwt) {
        try {
            return jwt.getJWTClaimsSet();
        } catch (ParseException e) {
            throw new InvalidSocialIdTokenException("Failed to read id_token claims", e);
        }
    }

    private void verifyClaims(String providerKey, SocialProperties.Provider config, JWTClaimsSet claims) {
        if (!config.issuer().equals(claims.getIssuer())) {
            throw new InvalidSocialIdTokenException(
                    providerKey + " id_token has an unexpected iss: " + claims.getIssuer());
        }

        List<String> audiences = claims.getAudience();
        if (audiences == null || config.audiences().stream().noneMatch(audiences::contains)) {
            throw new InvalidSocialIdTokenException(
                    providerKey + " id_token aud is not in the allow list: " + audiences);
        }

        Date expiresAt = claims.getExpirationTime();
        if (expiresAt == null) {
            throw new InvalidSocialIdTokenException(providerKey + " id_token has no exp");
        }
        Instant now = clock.instant();
        if (expiresAt.toInstant().plus(properties.clockSkew()).isBefore(now)) {
            throw new InvalidSocialIdTokenException(providerKey + " id_token has expired");
        }

        if (claims.getSubject() == null || claims.getSubject().isBlank()) {
            throw new InvalidSocialIdTokenException(providerKey + " id_token has no sub");
        }
    }

    private static String stringClaim(JWTClaimsSet claims, String name) {
        Object value = claims.getClaim(name);
        return value == null ? null : value.toString();
    }

    /** Apple은 email_verified를 문자열 {@code "true"}로 주기도 한다. */
    private static boolean emailVerified(JWTClaimsSet claims) {
        Object value = claims.getClaim("email_verified");
        if (value instanceof Boolean bool) {
            return bool;
        }
        if (value instanceof String text) {
            return Boolean.parseBoolean(text);
        }
        return false;
    }
}
