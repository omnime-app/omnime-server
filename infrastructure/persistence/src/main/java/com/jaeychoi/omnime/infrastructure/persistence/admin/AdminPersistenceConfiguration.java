package com.jaeychoi.omnime.infrastructure.persistence.admin;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.admin.AdminAuditLogRepository;
import com.jaeychoi.omnime.domain.admin.AdminRepository;
import com.jaeychoi.omnime.domain.admin.directory.AdminUserDirectoryRepository;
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

    /** 회원 훑기도 읽기 전용 집계다. 운영 지표와 같은 이유로 JPA가 아니다. */
    @Bean
    AdminUserDirectoryRepository adminUserDirectoryRepository(JdbcTemplate jdbc) {
        return new JdbcAdminUserDirectoryRepository(jdbc);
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
