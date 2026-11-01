package com.jaeychoi.omnime.app.api.controller;

import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import com.jaeychoi.omnime.domain.admin.AdminAccessDeniedException;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AuthorizeAdminAccess;

import lombok.RequiredArgsConstructor;

/**
 * 관리 API({@code /admin/v1/**}, 로그인·로그아웃 빼고)의 등급을 <b>한 자리에서</b> 본다. 끝점마다 손으로 부르던 때는 한
 * 컨트롤러(운영 지표 열 개)가 통째로 빠져 정지된 관리자도 남은 세션으로 지표를 봤다(2026-11-01).
 *
 * <p>표시가 없으면 {@code VIEWER}다. 더 높은 등급은 {@link RequiresAdminRole}로 적는다. 토큰의 등급을 믿지 않고 요청마다 계정을
 * 다시 읽는 것은 {@link AuthorizeAdminAccess}가 하던 그대로다 — 막힌 계정은 {@link AdminAccessDeniedException}으로 403이다.
 *
 * <p>본문을 읽고 검증하기 <b>전</b>에 막는다. 정지된 관리자는 요청 모양이 맞든 틀리든 403을 받는다.
 */
@RequiredArgsConstructor
public class AdminRoleInterceptor implements HandlerInterceptor {

    private final AuthorizeAdminAccess authorize;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod method)) {
            return true;
        }
        authorize.require(adminId(), required(method));
        return true;
    }

    static AdminRole required(HandlerMethod method) {
        RequiresAdminRole onMethod =
                AnnotatedElementUtils.findMergedAnnotation(method.getMethod(), RequiresAdminRole.class);
        if (onMethod != null) {
            return onMethod.value();
        }
        RequiresAdminRole onType =
                AnnotatedElementUtils.findMergedAnnotation(method.getBeanType(), RequiresAdminRole.class);
        return onType != null ? onType.value() : AdminRole.VIEWER;
    }

    /** 보안 체인이 이미 관리자 토큰을 요구했다. 그래도 없으면 열지 않는다. */
    private static UUID adminId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken token && token.isAuthenticated()) {
            return UUID.fromString(token.getToken().getSubject());
        }
        throw new AdminAccessDeniedException("no admin session");
    }
}
