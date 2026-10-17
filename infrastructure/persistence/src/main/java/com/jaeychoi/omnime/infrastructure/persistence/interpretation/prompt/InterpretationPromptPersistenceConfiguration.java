package com.jaeychoi.omnime.infrastructure.persistence.interpretation.prompt;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptVersions;

/** AI 지시문의 판과 켠 기록을 담는 어댑터를 배선한다. */
@Configuration
class InterpretationPromptPersistenceConfiguration {

    @Bean
    PromptVersions promptVersions(NamedParameterJdbcTemplate jdbc) {
        return new JdbcPromptVersions(jdbc);
    }
}
