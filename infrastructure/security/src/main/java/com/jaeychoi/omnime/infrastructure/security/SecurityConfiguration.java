package com.jaeychoi.omnime.infrastructure.security;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.List;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import jakarta.servlet.DispatcherType;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.web.SecurityFilterChain;

import com.jaeychoi.omnime.domain.user.account.NicknameGenerator;
import com.jaeychoi.omnime.domain.user.auth.port.SignupTokenService;
import com.jaeychoi.omnime.domain.user.auth.port.TokenIssuer;
import com.nimbusds.jose.jwk.source.ImmutableSecret;

import lombok.extern.slf4j.Slf4j;

@Configuration
@EnableConfigurationProperties(JwtProperties.class)
@Slf4j
public class SecurityConfiguration {

    private static final int MIN_SECRET_BYTES = 32;

    /**
     * 사용자 API의 체인. {@link AdminSecurityConfiguration}이 {@code /admin/**}를 먼저 잡고, 남은
     * 모든 요청이 여기로 온다 — 체인이 둘이 되면 순서를 명시하지 않을 수 없다.
     */
    @Bean
    @Order(AdminSecurityConfiguration.ORDER + 1)
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http.csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // 에러 디스패치에 인증을 요구하면 Spring Security가 /error 포워드를 가로채
                        // 실제 400/500을 본문 없는 401로 바꿔 버린다. 상태 코드를 그대로 내보내기 위한 줄이다.
                        .dispatcherTypeMatchers(DispatcherType.ERROR, DispatcherType.ASYNC)
                        .permitAll()
                        // 하위 경로까지 연다. liveness와 readiness가 여기 있고, 그것을 부르는 것은
                        // 로그인할 수 없는 것들이다 — 컨테이너 런타임과 로드밸런서. 정확히
                        // "/actuator/health"만 열어 두면 둘 다 401을 받고, 증상은 "앱이 뜨자마자
                        // 죽는다"로 나타난다. 노출한 엔드포인트가 health와 info뿐이라 여기서 새는 것은 없다.
                        .requestMatchers("/actuator/health/**")
                        .permitAll()
                        .requestMatchers("/v1/auth/**")
                        .permitAll()
                        // 제공자가 브라우저를 되돌리는 자리다. 로그인 토큰이 실릴 수 없고, 주인은 state로 찾는다.
                        .requestMatchers(org.springframework.http.HttpMethod.GET, "/v1/integrations/*/callback")
                        .permitAll()
                        // 제공자가 메시지를 보내오는 자리다. 마찬가지로 로그인 토큰이 실릴 수 없고,
                        // 신원은 제공자별 서명 검증으로만 선다.
                        .requestMatchers(org.springframework.http.HttpMethod.POST, "/v1/integrations/*/events")
                        .permitAll()
                        // 운영 채널의 버튼·창. 채널은 우리 토큰을 갖고 오지 않는다 — 본문이 Ed25519로 서명돼 있고, 서명이 서지 않으면
                        // 아무것도 하지 않는다. 누른 사람은 운영자 짝으로만 믿는다.
                        .requestMatchers(org.springframework.http.HttpMethod.POST, "/v1/ops/interactions")
                        .permitAll()
                        // Apple 서버 알림. Apple은 우리 토큰을 갖고 오지 않는다 — 대신 본문 전체가 Apple 인증서로
                        // 서명돼 있고, 서명을 검증하지 못하면 아무것도 반영하지 않는다.
                        .requestMatchers(
                                org.springframework.http.HttpMethod.POST, "/v1/billing/app-store/notifications")
                        .permitAll()
                        // 약관·개인정보처리방침은 가입 화면에서 로그인 전에 보여야 한다.
                        .requestMatchers("/v1/policies/**")
                        .permitAll()
                        // 점검 공지는 로그인하지 못하는 상황에서도 보여야 한다.
                        .requestMatchers("/v1/notices/**")
                        .permitAll()
                        // 테마 목록은 누구에게나 같고 개인 정보가 없다. 로그인 화면도 테마를 입는다.
                        .requestMatchers(org.springframework.http.HttpMethod.GET, "/v1/themes")
                        .permitAll()
                        // 앱 버전 정책. 로그인 화면에서도 옛 앱을 막을 수 있어야 하고, 누구에게나 같은 값이다.
                        .requestMatchers(org.springframework.http.HttpMethod.GET, "/v1/app-versions/*")
                        .permitAll()
                        // API 스펙. 운영에서 닫으려면 springdoc.api-docs.enabled=false 로 끈다.
                        .requestMatchers("/v3/api-docs/**")
                        .permitAll()
                        .anyRequest()
                        .authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()))
                .build();
    }

    @Bean
    SecretKey jwtSecretKey(JwtProperties properties) {
        String secret = properties.secret();
        if (secret == null || secret.isBlank()) {
            log.warn("security.jwt.secret이 비어 있어 임시 키를 생성했다. "
                    + "재시작하면 발급된 토큰이 모두 무효가 된다. 운영에서는 JWT_SECRET을 반드시 설정할 것.");
            byte[] generated = new byte[MIN_SECRET_BYTES];
            new SecureRandom().nextBytes(generated);
            return new SecretKeySpec(generated, "HmacSHA256");
        }

        byte[] key = secret.getBytes(StandardCharsets.UTF_8);
        if (key.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "security.jwt.secret is shorter than the " + MIN_SECRET_BYTES + " bytes HS256 requires");
        }
        return new SecretKeySpec(key, "HmacSHA256");
    }

    @Bean
    JwtEncoder jwtEncoder(SecretKey jwtSecretKey) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(jwtSecretKey));
    }

    /**
     * Resource server가 쓰는 디코더. {@code aud=access}를 요구한다.
     *
     * <p>이 검사가 없으면 같은 키로 서명된 가입 토큰을 {@code Authorization: Bearer}로 제시해
     * 인증된 요청을 만들 수 있다.
     */
    @Bean
    JwtDecoder jwtDecoder(SecretKey jwtSecretKey) {
        return decoderRequiringAudience(jwtSecretKey, JwtTokenIssuer.AUDIENCE);
    }

    static NimbusJwtDecoder decoderRequiringAudience(SecretKey key, String audience) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefault(),
                new JwtClaimValidator<List<String>>(JwtClaimNames.AUD, aud -> aud != null && aud.contains(audience))));
        return decoder;
    }

    /** 가입 토큰 전용 디코더. aud 검사는 {@link JwtSignupTokenService}가 한다. */
    private static NimbusJwtDecoder signupTokenDecoder(SecretKey key) {
        return NimbusJwtDecoder.withSecretKey(key)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
    }

    @Bean
    SignupTokenService signupTokenService(JwtEncoder jwtEncoder, SecretKey jwtSecretKey, JwtProperties properties) {
        return new JwtSignupTokenService(
                jwtEncoder,
                signupTokenDecoder(jwtSecretKey),
                properties.issuer(),
                properties.signupTokenTtl(),
                Clock.systemUTC());
    }

    /** 복구 토큰은 가입 토큰과 같은 수명이다. 둘 다 소셜 인증을 막 마친 사람이 곧바로 쓰는 토큰이다. */
    @Bean
    com.jaeychoi.omnime.domain.user.auth.port.RestoreTokenService restoreTokenService(
            JwtEncoder jwtEncoder, SecretKey jwtSecretKey, JwtProperties properties) {
        return new JwtRestoreTokenService(
                jwtEncoder,
                signupTokenDecoder(jwtSecretKey),
                properties.issuer(),
                properties.signupTokenTtl(),
                Clock.systemUTC());
    }

    @Bean
    NicknameGenerator nicknameGenerator() {
        return new SecureRandomNicknameGenerator(new SecureRandom());
    }

    @Bean
    TokenIssuer tokenIssuer(JwtEncoder jwtEncoder, JwtProperties properties) {
        return new JwtTokenIssuer(jwtEncoder, properties.issuer(), properties.accessTokenTtl(), Clock.systemUTC());
    }
}
