package com.jaeychoi.omnime.app.api.logging;

import org.springframework.boot.autoconfigure.security.SecurityProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * 두 필터를 필터 체인의 다른 높이에 건다. 순서가 이 기능의 전부다.
 *
 * <ul>
 *   <li>{@link RequestTraceFilter} — 보안 체인 <b>바깥</b>. 인증에 실패해 401로 끊긴 요청도
 *       상관 id를 받고 한 줄로 남아야 한다. {@code MaintenanceFilter}가
 *       {@code HIGHEST_PRECEDENCE}를 이미 쓰고 있어 그 바로 다음이다.
 *   <li>{@link AuthenticatedUserFilter} — 보안 체인 <b>안쪽</b>. Spring Security가
 *       {@code SecurityContextHolder}를 자기 {@code finally}에서 비우므로, 바깥에서는 principal을
 *       읽을 수 없다.
 * </ul>
 */
@Configuration
@EnableConfigurationProperties(AccessLogProperties.class)
public class AccessLogConfig {

    @Bean
    FilterRegistrationBean<RequestTraceFilter> requestTraceFilter(AccessLogProperties properties) {
        FilterRegistrationBean<RequestTraceFilter> registration =
                new FilterRegistrationBean<>(new RequestTraceFilter(properties));
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 1);
        return registration;
    }

    @Bean
    FilterRegistrationBean<AuthenticatedUserFilter> authenticatedUserFilter() {
        FilterRegistrationBean<AuthenticatedUserFilter> registration =
                new FilterRegistrationBean<>(new AuthenticatedUserFilter());
        registration.setOrder(SecurityProperties.DEFAULT_FILTER_ORDER + 1);
        return registration;
    }
}
