package com.jaeychoi.omnime.infrastructure.persistence.interpretation.category;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.interpretation.proposal.category.RecommendedCategories;

/** 제안마다 적어 둔 추천 종류를 담는 어댑터를 배선한다. */
@Configuration
class InterpretationCategoryPersistenceConfiguration {

    @Bean
    RecommendedCategories recommendedCategories(NamedParameterJdbcTemplate jdbc) {
        return new JdbcRecommendedCategories(jdbc);
    }
}
