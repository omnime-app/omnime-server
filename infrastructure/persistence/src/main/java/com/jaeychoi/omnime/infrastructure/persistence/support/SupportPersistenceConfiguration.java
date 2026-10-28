package com.jaeychoi.omnime.infrastructure.persistence.support;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.support.SupportCases;

/** {@code domain:support}가 선언한 포트의 어댑터를 배선한다. */
@Configuration
class SupportPersistenceConfiguration {

    @Bean
    SupportCases supportCases(NamedParameterJdbcTemplate jdbc) {
        return new JdbcSupportCases(jdbc);
    }
}
