package com.jaeychoi.omnime.infrastructure.persistence.admin;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.jaeychoi.omnime.domain.admin.AdminAuditLogRepository;
import com.jaeychoi.omnime.domain.admin.AdminRepository;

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
}
