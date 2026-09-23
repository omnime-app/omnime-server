package com.jaeychoi.omnime.app.api.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 관리 콘솔과 사용자 API의 <b>경계</b>를 고정한다. 둘은 같은 키로 서명된 토큰을 쓰므로, 서로의 문을
 * 열지 못하게 하는 것은 서명이 아니라 {@code aud}뿐이다.
 *
 * <p>이 테스트가 없으면 체인 순서를 바꾸거나 디코더를 하나로 합치는 리팩터링이 조용히 통과한다 —
 * 그 순간 사용자 액세스 토큰 하나로 관리 콘솔 전체가 열린다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminSecurityBoundaryTest {

    /**
     * 핸들러가 <b>없는</b> 경로다. 인증을 통과했는지(404) 못 했는지(401)로만 읽는다.
     *
     * <p>실재하는 엔드포인트를 쓰면 안 된다 — 테스트 프로파일에 DB가 없어 500이 나고, 그 500이
     * 인증 성공을 뜻하는지 실패를 뜻하는지 읽는 사람이 매번 되짚어야 한다. 실제로 여기에
     * {@code /admin/v1/overview}를 적어 뒀다가 그 엔드포인트가 생기는 순간 두 테스트가 깨졌다.
     */
    private static final String ADMIN_ENDPOINT = "/admin/v1/no-such-endpoint";

    /** 사용자 체인이 그대로인지 보는 자리. 마찬가지로 핸들러가 없는 경로다. */
    private static final String USER_ENDPOINT = "/v1/no-such-endpoint";

    /** {@code AdminSessionCookie.NAME}. 계약이므로 값을 바꾸면 콘솔이 로그아웃된다. */
    private static final String SESSION_COOKIE = "omnime_admin_session";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtEncoder jwtEncoder;

    @Autowired
    private JdbcTemplate jdbc;

    private String tokenWithAudience(String audience) {
        return tokenWithAudience(audience, UUID.randomUUID());
    }

    private String tokenWithAudience(String audience, UUID subject) {
        Instant issuedAt = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("omnime")
                .audience(List.of(audience))
                .subject(subject.toString())
                .claim("role", "OWNER")
                .issuedAt(issuedAt)
                .expiresAt(issuedAt.plus(10, ChronoUnit.MINUTES))
                .build();
        return jwtEncoder
                .encode(JwtEncoderParameters.from(
                        JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    /**
     * <b>로그인하지 않은 브라우저는 401을 받아야 한다.</b> 콘솔은 첫 화면에서 이것을 부르는데,
     * 예전에는 {@code /admin/v1/auth/**}가 통째로 열려 있어 익명 요청이 컨트롤러까지 닿았다.
     * 그 자리는 {@code @AuthenticationPrincipal Jwt}가 있다고 보고 {@code getSubject()}를 부르므로
     * 토큰이 없으면 NPE가 나고, 사용자는 <b>500</b>을 받았다 — "로그인 안 됨"을 알아볼 수 없는 답이다.
     */
    @Test
    void theSessionEndpointRequiresAToken() throws Exception {
        mockMvc.perform(get("/admin/v1/auth/session")).andExpect(status().isUnauthorized());
    }

    /** 로그인 자리에는 세션이 실릴 수 없다. 여기까지 잠그면 아무도 로그인할 수 없다. */
    @Test
    void signingInStaysOpenWithoutAToken() throws Exception {
        mockMvc.perform(post("/admin/v1/auth/sign-in")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    /** 로그아웃은 이미 만료된 세션도 쿠키를 걷을 수 있어야 한다. */
    @Test
    void signingOutStaysOpenWithoutAToken() throws Exception {
        mockMvc.perform(post("/admin/v1/auth/sign-out")).andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("사용자 액세스 토큰으로는 관리 콘솔이 열리지 않는다")
    void anAccessTokenDoesNotOpenTheAdminConsole() throws Exception {
        mockMvc.perform(get(ADMIN_ENDPOINT).header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenWithAudience("access")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("관리자 토큰은 사용자 API를 열지 못한다")
    void anAdminTokenDoesNotOpenTheUserApi() throws Exception {
        mockMvc.perform(get("/v1/schedules").header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenWithAudience("admin")))
                .andExpect(status().isUnauthorized());
    }

    /**
     * 회귀 확인. 체인이 둘이 되었어도 사용자 API의 인증은 그대로여야 한다.
     *
     * <p>없는 경로를 쓰는 이유는 저장소에 닿지 않기 위해서다 — 404가 나왔다는 것은 인증을 통과하고
     * 라우팅까지 갔다는 뜻이다. 실제 엔드포인트를 쓰면 DB가 없어 500이 나고, 그 500이 인증 성공을
     * 뜻하는지 실패를 뜻하는지 읽는 사람이 매번 되짚어야 한다.
     */
    @Test
    @DisplayName("사용자 액세스 토큰은 사용자 API를 그대로 연다")
    void anAccessTokenStillOpensTheUserApi() throws Exception {
        // 토큰의 주인이 살아 있는 계정이어야 한다(ActiveAccountFilter). 없는 사람의 토큰은 401이다.
        UUID userId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO users (id, timezone, nickname) VALUES (?, 'Asia/Seoul', ?)",
                userId,
                "boundary-" + userId.toString().substring(0, 8));
        try {
            mockMvc.perform(get(USER_ENDPOINT)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenWithAudience("access", userId)))
                    .andExpect(status().isNotFound());
        } finally {
            jdbc.update("DELETE FROM users WHERE id = ?", userId);
        }
    }

    /** 없는 사람(또는 탈퇴한 사람)의 토큰은 서명이 맞아도 통하지 않는다. */
    @Test
    @DisplayName("살아 있지 않은 계정의 액세스 토큰은 401이다")
    void anAccessTokenOfNoLiveAccountIsRefused() throws Exception {
        mockMvc.perform(get(USER_ENDPOINT).header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenWithAudience("access")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("토큰이 없으면 사용자 API는 여전히 401이다")
    void theUserApiStillRequiresAToken() throws Exception {
        mockMvc.perform(get(USER_ENDPOINT)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("토큰이 없으면 관리 콘솔은 401이다")
    void theAdminConsoleRequiresAToken() throws Exception {
        mockMvc.perform(get(ADMIN_ENDPOINT)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("관리자 토큰은 인증을 통과한다 — 없는 경로라 404다")
    void anAdminTokenPassesAuthentication() throws Exception {
        mockMvc.perform(get(ADMIN_ENDPOINT).header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenWithAudience("admin")))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("세션 쿠키만으로 인증을 통과한다 — 콘솔은 토큰을 들고 있지 않는다")
    void aSessionCookiePassesAuthentication() throws Exception {
        mockMvc.perform(get(ADMIN_ENDPOINT).cookie(new Cookie(SESSION_COOKIE, tokenWithAudience("admin"))))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("사용자 토큰을 세션 쿠키에 실어도 콘솔은 열리지 않는다")
    void anAccessTokenInTheSessionCookieIsRejected() throws Exception {
        mockMvc.perform(get(ADMIN_ENDPOINT).cookie(new Cookie(SESSION_COOKIE, tokenWithAudience("access"))))
                .andExpect(status().isUnauthorized());
    }

    /**
     * 세션 쿠키는 {@code /admin} 경로에만 실린다. 사용자 API에 관리자 세션이 함께 나가는 일이
     * 구조적으로 없어야 하고, 실려 오더라도 사용자 체인은 그 쿠키를 보지 않는다.
     */
    @Test
    @DisplayName("사용자 API는 관리자 세션 쿠키를 인증으로 받지 않는다")
    void theUserApiIgnoresTheAdminSessionCookie() throws Exception {
        mockMvc.perform(get("/v1/schedules").cookie(new Cookie(SESSION_COOKIE, tokenWithAudience("admin"))))
                .andExpect(status().isUnauthorized());
    }

    /**
     * <b>CORS는 설정하지 않는다. 없는 것이 설계다.</b>
     *
     * <p>콘솔과 관리 API는 nginx가 같은 호스트에 놓으므로 브라우저에게 같은 오리진이다 — 교차 출처
     * 요청이 애초에 일어나지 않는다. 로컬 개발도 dev 서버 프록시로 같은 오리진를 유지한다.
     *
     * <p>이 테스트가 지키는 것은 <b>누군가 편의로 CORS를 여는 것</b>이다. 세션이 쿠키이므로
     * 교차 출처를 허용하는 순간 {@code allowCredentials}가 따라붙고, 그러면 다른 사이트의
     * 자바스크립트가 로그인된 관리자의 브라우저로 관리 API를 부를 수 있다. 전역
     * {@code CorsConfigurationSource} 빈 하나면 두 체인이 함께 열리므로 여기서 잡는다.
     */
    @Test
    @DisplayName("교차 출처 요청에 허용 헤더를 내주지 않는다")
    void doesNotGrantCrossOriginAccess() throws Exception {
        mockMvc.perform(options(ADMIN_ENDPOINT)
                        .header(HttpHeaders.ORIGIN, "https://evil.example")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"))
                .andExpect(header().doesNotExist("Access-Control-Allow-Credentials"));
    }

    /** 로그인 자리도 마찬가지다. 여기가 열리면 다른 사이트가 자격 시도를 대신 보낼 수 있다. */
    @Test
    @DisplayName("로그인 경로도 교차 출처로 열려 있지 않다")
    void doesNotGrantCrossOriginAccessToSignIn() throws Exception {
        mockMvc.perform(options("/admin/v1/auth/sign-in")
                        .header(HttpHeaders.ORIGIN, "https://evil.example")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    /**
     * 로그인 자리만 토큰 없이 열려 있다. 본문 검증(400)까지 왔다는 것은 필터가 아니라 컨트롤러가
     * 답했다는 뜻이다 — 저장소에 닿지 않으므로 이 테스트는 DB 없이 성립한다.
     */
    @Test
    @DisplayName("관리자 로그인 경로는 토큰 없이 열려 있다")
    void theAdminSignInPathIsOpen() throws Exception {
        mockMvc.perform(post("/admin/v1/auth/sign-in")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }
}
