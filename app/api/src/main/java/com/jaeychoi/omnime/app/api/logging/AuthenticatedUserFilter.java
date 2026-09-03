package com.jaeychoi.omnime.app.api.logging;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.MDC;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 인증된 사용자 id를 MDC와 요청 속성에 싣는다. {@link RequestTraceFilter}와 나눠 놓은 이유는
 * <b>둘이 서 있어야 하는 자리가 다르기 때문</b>이다.
 *
 * <p>Spring Security는 {@code SecurityContextHolder}를 자기 필터의 {@code finally}에서 비운다.
 * 보안 체인 바깥에 있는 {@link RequestTraceFilter}가 {@code chain.doFilter} 뒤에 principal을 읽으면
 * 언제나 비어 있다. 그래서 이 필터는 보안 체인 <i>안쪽</i>({@code DEFAULT_FILTER_ORDER + 1})에
 * 서고, 아직 컨텍스트가 살아 있는 동안 값을 요청 속성으로 옮겨 바깥 필터에 넘긴다.
 *
 * <p>반대로 상관 id는 인증에 실패한 401까지 포함해 모든 요청에 있어야 하므로 바깥에 남는다.
 * 인증 전에 끊긴 요청은 사용자 id 없이 기록되는데, 그건 정보 부족이 아니라 사실이다.
 *
 * <p>싣는 것은 사용자 id(JWT {@code sub}) 하나다. 이메일·닉네임·토큰은 싣지 않는다 — 로그는
 * 사람을 특정하는 자리가 아니라 요청을 잇는 자리다.
 */
public class AuthenticatedUserFilter extends OncePerRequestFilter {

    static final String USER_ID_ATTRIBUTE = AuthenticatedUserFilter.class.getName() + ".userId";

    private static final String ANONYMOUS = "-";

    /** 인증 전에 끝난 요청도 한 줄로 남아야 하므로 없음은 {@code null}이 아니라 {@code "-"}다. */
    static String userIdOf(HttpServletRequest request) {
        Object userId = request.getAttribute(USER_ID_ATTRIBUTE);
        return userId instanceof String value ? value : ANONYMOUS;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String userId = currentUserId();
        if (userId == null) {
            chain.doFilter(request, response);
            return;
        }

        request.setAttribute(USER_ID_ATTRIBUTE, userId);
        MDC.put(RequestTraceFilter.USER_ID_KEY, userId);
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(RequestTraceFilter.USER_ID_KEY);
        }
    }

    private static String currentUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            return null;
        }
        String name = authentication.getName();
        return name == null || name.isBlank() ? null : name;
    }
}
