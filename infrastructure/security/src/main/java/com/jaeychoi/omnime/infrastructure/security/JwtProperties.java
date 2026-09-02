package com.jaeychoi.omnime.infrastructure.security;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code issuer}는 RFC 7519의 StringOrURI다. 평문("omnime")을 쓰고 있으므로
 * Spring의 {@code Jwt#getIssuer()}(URL 변환을 강제한다)로 읽지 말고
 * {@code getClaimAsString("iss")}를 쓴다.
 */
@ConfigurationProperties(prefix = "security.jwt")
public record JwtProperties(
        String issuer, String secret, Duration accessTokenTtl, Duration signupTokenTtl, Duration adminTokenTtl) {}
