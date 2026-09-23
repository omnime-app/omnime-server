package com.jaeychoi.omnime.infrastructure.persistence.appversion;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.appversion.AppVersionPolicyRepository;

/** {@code domain:appversion}이 선언한 포트의 어댑터를 배선한다. */
@Configuration
class AppVersionPersistenceConfiguration {

    @Bean
    AppVersionPolicyRepository appVersionPolicyRepository(JdbcTemplate jdbc) {
        return new JdbcAppVersionPolicyRepository(jdbc);
    }
}
