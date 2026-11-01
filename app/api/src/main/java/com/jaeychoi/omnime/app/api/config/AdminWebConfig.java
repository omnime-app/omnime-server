package com.jaeychoi.omnime.app.api.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import com.jaeychoi.omnime.app.api.controller.AdminRoleInterceptor;
import com.jaeychoi.omnime.domain.admin.AuthorizeAdminAccess;

import lombok.RequiredArgsConstructor;

/**
 * 관리 API 전부에 등급 검사를 건다. 열어 두는 것은 보안 체인이 토큰 없이 들이는 로그인·로그아웃 둘뿐이다 — 여기 목록과
 * {@code AdminSecurityConfiguration}의 {@code permitAll}이 같아야 한다.
 */
@Configuration
@RequiredArgsConstructor
public class AdminWebConfig implements WebMvcConfigurer {

    private final AuthorizeAdminAccess authorize;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new AdminRoleInterceptor(authorize))
                .addPathPatterns("/admin/v1/**")
                .excludePathPatterns("/admin/v1/auth/sign-in", "/admin/v1/auth/sign-out");
    }
}
