package com.jaeychoi.omnime.infrastructure.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

import com.jaeychoi.omnime.domain.admin.Admin;
import com.jaeychoi.omnime.domain.admin.AdminAccessToken;
import com.jaeychoi.omnime.domain.admin.AdminTokenIssuer;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class AdminJwtTokenIssuer implements AdminTokenIssuer {

    /**
     * 사용자 액세스 토큰({@code aud=access})·가입 토큰과 같은 키로 서명되므로 용도를 aud로 가른다.
     * 이 값이 없으면 사용자 토큰 하나로 관리 콘솔의 문이 열린다.
     */
    static final String AUDIENCE = "admin";

    /** 권한 클레임 이름. {@link AdminSecurityConfiguration}이 이 이름으로 읽는다. */
    static final String ROLE_CLAIM = "role";

    private final JwtEncoder encoder;
    private final String issuer;
    private final Duration tokenTtl;
    private final Clock clock;

    @Override
    public AdminAccessToken issue(Admin admin) {
        Instant issuedAt = clock.instant();
        Instant expiresAt = issuedAt.plus(tokenTtl);

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .audience(List.of(AUDIENCE))
                .subject(admin.id().toString())
                .claim(ROLE_CLAIM, admin.role().name())
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .build();

        String value = encoder.encode(JwtEncoderParameters.from(
                        JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();

        return new AdminAccessToken(value, expiresAt);
    }
}
