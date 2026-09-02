package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 세션 쿠키의 <b>속성</b>을 고정한다. 하나라도 빠지면 조용히 약해지고, 약해진 것이 화면에 드러나지 않는다.
 *
 * <p>로그아웃 응답으로 검사하는 이유는 로그인이 저장소를 필요로 하기 때문이다. 두 응답 모두 같은
 * {@code AdminSessionCookie}가 만들므로 속성은 하나다 — 로그아웃은 값이 비고 수명이 0일 뿐이다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminSessionCookieContractTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("세션 쿠키는 httpOnly · SameSite=Strict이고 /admin 경로에만 실린다")
    void pinsTheSessionCookieAttributes() throws Exception {
        String setCookie = mockMvc.perform(post("/admin/v1/auth/sign-out"))
                .andExpect(status().isNoContent())
                .andReturn()
                .getResponse()
                .getHeader(HttpHeaders.SET_COOKIE);

        assertThat(setCookie).isNotNull();
        // 자바스크립트가 읽을 수 없어야 XSS가 토큰을 페이지 밖으로 내가지 못한다.
        assertThat(setCookie).contains("HttpOnly");
        // 다른 사이트에서 시작된 요청에는 실리지 않는다. CSRF 토큰 없이도 위조 요청이 인증되지 않는다.
        assertThat(setCookie).contains("SameSite=Strict");
        // 사용자 API(/v1/**)에는 관리자 세션이 함께 나가지 않는다.
        assertThat(setCookie).contains("Path=/admin");
        assertThat(setCookie).startsWith("omnime_admin_session=");
    }

    @Test
    @DisplayName("로그아웃은 만료된 세션으로도 쿠키를 걷는다")
    void clearsTheCookieWithoutASession() throws Exception {
        String setCookie = mockMvc.perform(post("/admin/v1/auth/sign-out"))
                .andReturn()
                .getResponse()
                .getHeader(HttpHeaders.SET_COOKIE);

        // 쿠키가 httpOnly라 콘솔이 스스로 지울 수 없다. 서버가 걷어 주지 않으면 지울 방법이 없다.
        assertThat(setCookie).contains("Max-Age=0");
    }
}
