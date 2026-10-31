package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import com.jaeychoi.omnime.domain.schedule.shift.ShiftBatchLimit;
import com.jaeychoi.omnime.domain.user.auth.exception.InvalidAccessTokenSubjectException;

/**
 * 액세스 토큰의 {@code sub}이 UUID가 아닐 때의 계약. 서명도 {@code aud=access}도 통과한 토큰만 여기까지
 * 오므로 정상 동작 중에는 나오지 않지만, <b>나왔을 때 500이면 그 사용자는 앱의 모든 화면에서 같은 벽을
 * 만나고 앱은 그것을 서버 장애로 읽는다.</b> 어긋난 것은 우리 상태가 아니라 제시된 자격 증명이고,
 * 앱이 할 일은 재시도가 아니라 재발급이다.
 */
class AuthenticatedUserIdTest {

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new MeController(
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    TestGuards.allowing(),
                    null,
                    new ShiftBatchLimit(62)))
            .setCustomArgumentResolvers(new AccessTokenWithSubject("kakao-sub-1"))
            .setControllerAdvice(new ApiExceptionHandler())
            .build();

    @Test
    void readsTheSubjectAsTheUserId() {
        UUID userId = UUID.randomUUID();

        assertThat(AuthenticatedUserId.of(accessTokenWith(userId.toString()))).isEqualTo(userId);
    }

    @Test
    void treatsASubjectThatIsNotAUserIdAsAnAuthenticationFailure() {
        assertThatThrownBy(() -> AuthenticatedUserId.of(accessTokenWith("kakao-sub-1")))
                .isInstanceOf(InvalidAccessTokenSubjectException.class);
    }

    /**
     * 유스케이스 대역을 하나도 넣지 않았다. 그래도 500이 아니라 401이 나와야 한다 — 토큰을 읽는 자리가
     * 어떤 도메인 호출보다 앞이라는 뜻이고, 그것이 이 슬라이스의 모든 엔드포인트가 같은 답을 하는 이유다.
     */
    @Test
    void answersEveryEndpointOfTheSliceWith401RatherThan500() throws Exception {
        mockMvc.perform(get("/v1/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"));
    }

    private static Jwt accessTokenWith(String subject) {
        Instant issuedAt = Instant.parse("2026-01-01T00:00:00Z");
        return Jwt.withTokenValue("access")
                .header("alg", "HS256")
                .subject(subject)
                .issuedAt(issuedAt)
                .expiresAt(issuedAt.plus(Duration.ofMinutes(30)))
                .build();
    }

    /** {@link FixedAccessToken}과 같은 자리를 메우되 사용자 id가 아닌 {@code sub}을 넣는다. */
    private record AccessTokenWithSubject(String subject) implements HandlerMethodArgumentResolver {

        @Override
        public boolean supportsParameter(MethodParameter parameter) {
            return Jwt.class.equals(parameter.getParameterType());
        }

        @Override
        public Object resolveArgument(
                MethodParameter parameter,
                ModelAndViewContainer container,
                NativeWebRequest request,
                WebDataBinderFactory binderFactory) {
            return accessTokenWith(subject);
        }
    }
}
