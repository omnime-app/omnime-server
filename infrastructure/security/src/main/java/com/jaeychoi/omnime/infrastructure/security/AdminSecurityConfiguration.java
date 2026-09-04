package com.jaeychoi.omnime.infrastructure.security;

import java.time.Clock;
import java.util.List;

import javax.crypto.SecretKey;

import jakarta.servlet.DispatcherType;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

import com.jaeychoi.omnime.domain.admin.AdminPasswordHasher;
import com.jaeychoi.omnime.domain.admin.AdminTokenIssuer;

/**
 * 관리 콘솔({@code /admin/**})의 보안 경계. 사용자 API와 <b>필터체인을 나눈다.</b>
 *
 * <p>한 체인에 두 audience를 함께 두면 디코더가 하나뿐이라 둘 중 하나를 포기해야 한다. 체인을
 * 가르면 각자의 디코더를 갖고, 사용자 토큰은 {@code /admin/**}에서 서명이 맞아도 aud에서 걸린다.
 *
 * <p>먼저 잡아야 하므로 {@link Order}가 사용자 체인보다 앞이다.
 */
@Configuration
class AdminSecurityConfiguration {

    static final int ORDER = 1;

    @Bean
    @Order(ORDER)
    SecurityFilterChain adminSecurityFilterChain(HttpSecurity http, SecretKey jwtSecretKey) throws Exception {
        JwtAuthenticationConverter authenticationConverter = new JwtAuthenticationConverter();
        authenticationConverter.setJwtGrantedAuthoritiesConverter(AdminSecurityConfiguration::authorities);

        return http.securityMatcher("/admin/**")
                // CORS를 켜지 않는다. 콘솔과 이 API는 nginx가 같은 호스트에 놓으므로 브라우저에게
                // 같은 오리진이고, 교차 출처 요청이 일어날 자리가 없다. 세션이 쿠키이므로 여는
                // 순간 allowCredentials가 따라붙고, 그러면 다른 사이트의 자바스크립트가 로그인된
                // 관리자의 브라우저로 이 API를 부를 수 있다. AdminSecurityBoundaryTest가 잠근다.
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // 사용자 체인과 같은 이유다. 에러 디스패치에 인증을 요구하면 실제 상태 코드가
                        // 본문 없는 401로 바뀐다.
                        .dispatcherTypeMatchers(DispatcherType.ERROR, DispatcherType.ASYNC)
                        .permitAll()
                        // 로그인 자리에는 세션이 실릴 수 없고, 로그아웃은 이미 만료된 세션도
                        // 쿠키를 걷을 수 있어야 한다. **그 둘만 연다.**
                        //
                        // 예전에는 `/admin/v1/auth/**`를 통째로 열었는데, 그러면 `/session`까지
                        // 익명으로 컨트롤러에 닿는다. 그 자리는 `@AuthenticationPrincipal Jwt`가
                        // 있다고 보고 `getSubject()`를 부르므로 토큰이 null이면 NPE가 나고,
                        // 로그인하지 않은 브라우저가 **401이 아니라 500**을 받았다. 콘솔은 첫
                        // 화면에서 이것을 부르므로 "로그인 안 됨"을 알아볼 수 없었다.
                        .requestMatchers(HttpMethod.POST, "/admin/v1/auth/sign-in", "/admin/v1/auth/sign-out")
                        .permitAll()
                        .anyRequest()
                        .authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2
                        // 브라우저는 세션 쿠키로 온다. 콘솔 코드가 토큰을 들고 있지 않게 하려는 것이 목적이다.
                        .bearerTokenResolver(new AdminBearerTokenResolver())
                        .jwt(jwt -> jwt.decoder(SecurityConfiguration.decoderRequiringAudience(
                                        jwtSecretKey, AdminJwtTokenIssuer.AUDIENCE))
                                .jwtAuthenticationConverter(authenticationConverter)))
                .build();
    }

    /**
     * {@code role} 클레임을 하나의 권한으로 옮긴다. 등급의 포함 관계는 여기서 펼치지 않고
     * {@code AdminRole}이 판단한다 — 권한 문자열을 늘리면 규칙이 두 곳에 살게 된다.
     */
    private static List<GrantedAuthority> authorities(Jwt jwt) {
        String role = jwt.getClaimAsString(AdminJwtTokenIssuer.ROLE_CLAIM);
        return role == null ? List.of() : List.of(new SimpleGrantedAuthority("ROLE_" + role));
    }

    @Bean
    AdminTokenIssuer adminTokenIssuer(JwtEncoder jwtEncoder, JwtProperties properties) {
        return new AdminJwtTokenIssuer(jwtEncoder, properties.issuer(), properties.adminTokenTtl(), Clock.systemUTC());
    }

    /**
     * 로컬 http 개발에서만 {@code secure}를 끈다. {@code Secure} 쿠키는 평문 연결에 실리지 않아
     * 끄지 않으면 로그인 자체가 되지 않는다. 기본값이 {@code true}인 것이 중요하다 — 운영에서
     * 깜빡 잊는 쪽이 안전한 방향으로 넘어간다.
     */
    @Bean
    AdminSessionCookie adminSessionCookie(@Value("${admin.session.secure:true}") boolean secure) {
        return new AdminSessionCookie(secure);
    }

    @Bean
    AdminPasswordHasher adminPasswordHasher() {
        return new BCryptAdminPasswordHasher(new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder());
    }
}
