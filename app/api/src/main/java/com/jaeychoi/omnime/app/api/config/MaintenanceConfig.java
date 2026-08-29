package com.jaeychoi.omnime.app.api.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.app.api.controller.MaintenanceFilter;

/**
 * 점검 필터를 필터 체인 맨 앞에 건다. Spring Security 체인은 {@code -100}에 등록되므로 그보다 앞서야
 * 점검 중 인증되지 않은 요청도 401이 아니라 503으로 나간다.
 */
@Configuration
@EnableConfigurationProperties(MaintenanceProperties.class)
public class MaintenanceConfig {

    @Bean
    FilterRegistrationBean<MaintenanceFilter> maintenanceFilter(
            MaintenanceProperties properties, ObjectMapper objectMapper) {
        FilterRegistrationBean<MaintenanceFilter> registration =
                new FilterRegistrationBean<>(new MaintenanceFilter(properties, objectMapper));
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }
}
