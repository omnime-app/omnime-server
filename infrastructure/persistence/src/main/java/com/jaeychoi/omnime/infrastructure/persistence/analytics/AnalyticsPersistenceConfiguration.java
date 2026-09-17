package com.jaeychoi.omnime.infrastructure.persistence.analytics;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.analytics.AnalyticsEventRepository;
import com.jaeychoi.omnime.domain.analytics.UserActivityRepository;

/** {@code domain:analytics}가 선언한 포트의 JDBC 어댑터를 배선한다. */
@Configuration
class AnalyticsPersistenceConfiguration {

    @Bean
    AnalyticsEventRepository analyticsEventRepository(JdbcTemplate jdbc, ObjectMapper json) {
        return new JdbcAnalyticsEventRepository(jdbc, json);
    }

    @Bean
    UserActivityRepository userActivityRepository(JdbcTemplate jdbc) {
        return new JdbcUserActivityRepository(jdbc);
    }
}
