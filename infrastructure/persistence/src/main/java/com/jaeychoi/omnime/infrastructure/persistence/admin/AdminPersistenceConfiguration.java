package com.jaeychoi.omnime.infrastructure.persistence.admin;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.admin.AdminAuditLogRepository;
import com.jaeychoi.omnime.domain.admin.AdminRepository;
import com.jaeychoi.omnime.domain.admin.metrics.InterpretationQualityRepository;
import com.jaeychoi.omnime.domain.admin.metrics.OverviewMetricsRepository;
import com.jaeychoi.omnime.domain.admin.metrics.ScreeningMetricsRepository;

/** {@code domain:admin}이 선언한 포트의 JPA 어댑터를 배선한다. */
@Configuration
class AdminPersistenceConfiguration {

    @Bean
    AdminRepository adminRepository(AdminJpaRepository admins) {
        return new JpaAdminRepository(admins);
    }

    @Bean
    AdminAuditLogRepository adminAuditLogRepository(AdminAuditLogJpaRepository logs) {
        return new JpaAdminAuditLogRepository(logs);
    }

    @Bean
    OverviewMetricsRepository overviewMetricsRepository(JdbcTemplate jdbc) {
        return new JdbcOverviewMetricsRepository(jdbc);
    }

    @Bean
    InterpretationQualityRepository interpretationQualityRepository(JdbcTemplate jdbc) {
        return new JdbcInterpretationQualityRepository(jdbc);
    }

    @Bean
    ScreeningMetricsRepository screeningMetricsRepository(JdbcTemplate jdbc) {
        return new JdbcScreeningMetricsRepository(jdbc);
    }
}
