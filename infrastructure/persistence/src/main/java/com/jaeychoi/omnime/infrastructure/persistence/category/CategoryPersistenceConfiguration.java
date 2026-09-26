package com.jaeychoi.omnime.infrastructure.persistence.category;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.category.SharedCategoryColors;

/** {@code domain:category}가 선언한 포트의 어댑터를 배선한다. */
@Configuration
class CategoryPersistenceConfiguration {

    @Bean
    ScheduleCategoryRepository scheduleCategoryRepository(ScheduleCategoryJpaRepository categories) {
        return new JpaScheduleCategoryRepository(categories);
    }

    @Bean
    SharedCategoryColors sharedCategoryColors(NamedParameterJdbcTemplate jdbc) {
        return new JdbcSharedCategoryColors(jdbc);
    }
}
