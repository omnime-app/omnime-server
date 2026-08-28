package com.jaeychoi.omnime.infrastructure.security;

import java.text.ParseException;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.List;

import com.jaeychoi.omnime.domain.user.InvalidSocialIdTokenException;
import com.jaeychoi.omnime.domain.user.SocialIdTokenVerifier;
import com.jaeychoi.omnime.domain.user.SocialProvider;
import com.jaeychoi.omnime.domain.user.VerifiedIdentity;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

/**
 * 제공자 공개키로 id_token 서명과 클레임을 검증한다.
 *
 * <p>Nimbus의 {@code JWSVerificationKeySelector}를 쓰지 않고 kid로 직접 고른다. 공개키 캐시와
 * 로테이션 갱신 정책을 우리가 소유하기 위해서고, JWK에 {@code alg}가 없어도 검증되어야 하기
 * 때문이다. 대신 헤더 알고리즘이 RS256인지를 여기서 명시적으로 강제한다.
 */
final class OidcIdTokenVerifier implements SocialIdTokenVerifier {

    private final JwkSetCache jwkSetCache;
    private final SocialProperties properties;
    private final Clock clock;

    OidcIdTokenVerifier(JwkSetCache jwkSetCache, SocialProperties properties, Clock clock) {
        this.jwkSetCache = jwkSetCache;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public VerifiedIdentity verify(SocialProvider provider, String idToken) {
        SocialProperties.Provider config = properties.provider(provider);
        SignedJWT jwt = parse(idToken);

        if (!JWSAlgorithm.RS256.equals(jwt.getHeader().getAlgorithm())) {
            throw new InvalidSocialIdTokenException(
                    "지원하지 않는 서명 알고리즘이다: " + jwt.getHeader().getAlgorithm());
        }

        verifySignature(provider, jwt);
        JWTClaimsSet claims = claimsOf(jwt);
        verifyClaims(provider, config, claims);

        return new VerifiedIdentity(provider, claims.getSubject(), stringClaim(claims, "email"), emailVerified(claims));
    }

    private SignedJWT parse(String idToken) {
        try {
            return SignedJWT.parse(idToken);
        } catch (ParseException e) {
            throw new InvalidSocialIdTokenException("id_token을 파싱하지 못했다", e);
        }
    }

    private void verifySignature(SocialProvider provider, SignedJWT jwt) {
        String keyId = jwt.getHeader().getKeyID();
        RSAKey key = findKey(jwkSetCache.get(provider), keyId);

        // 모르는 kid면 키 로테이션으로 보고 1회 강제 갱신한다.
        if (key == null && jwkSetCache.allowForcedRefresh(provider)) {
            jwkSetCache.evict(provider);
            key = findKey(jwkSetCache.get(provider), keyId);
        }
        if (key == null) {
            throw new InvalidSocialIdTokenException(provider + " 공개키에서 kid를 찾지 못했다: " + keyId);
        }

        try {
            if (!jwt.verify(new RSASSAVerifier(key))) {
                throw new InvalidSocialIdTokenException(provider + " id_token 서명이 유효하지 않다");
            }
        } catch (JOSEException e) {
            throw new InvalidSocialIdTokenException(provider + " id_token 서명을 검증하지 못했다", e);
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
            throw new InvalidSocialIdTokenException("id_token 클레임을 읽지 못했다", e);
        }
    }

    private void verifyClaims(SocialProvider provider, SocialProperties.Provider config, JWTClaimsSet claims) {
        if (!config.issuer().equals(claims.getIssuer())) {
            throw new InvalidSocialIdTokenException(provider + " id_token의 iss가 다르다: " + claims.getIssuer());
        }

        List<String> audiences = claims.getAudience();
        if (audiences == null || config.audiences().stream().noneMatch(audiences::contains)) {
            throw new InvalidSocialIdTokenException(provider + " id_token의 aud가 허용 목록에 없다: " + audiences);
        }

        Date expiresAt = claims.getExpirationTime();
        if (expiresAt == null) {
            throw new InvalidSocialIdTokenException(provider + " id_token에 exp가 없다");
        }
        Instant now = clock.instant();
        if (expiresAt.toInstant().plus(properties.clockSkew()).isBefore(now)) {
            throw new InvalidSocialIdTokenException(provider + " id_token이 만료됐다");
        }

        if (claims.getSubject() == null || claims.getSubject().isBlank()) {
            throw new InvalidSocialIdTokenException(provider + " id_token에 sub이 없다");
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
