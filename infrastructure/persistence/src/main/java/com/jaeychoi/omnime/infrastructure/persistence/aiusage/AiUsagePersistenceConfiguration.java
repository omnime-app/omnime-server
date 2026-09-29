package com.jaeychoi.omnime.infrastructure.persistence.aiusage;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiUsageLedger;

/** AI 사용량 장부의 JDBC 어댑터를 배선한다. */
@Configuration
class AiUsagePersistenceConfiguration {

    @Bean
    AiUsageLedger aiUsageLedger(JdbcTemplate jdbc) {
        return new JdbcAiUsageLedger(jdbc);
    }
}
