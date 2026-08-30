package com.jaeychoi.omnime.infrastructure.persistence.category;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;

/** {@code domain:category}가 선언한 포트의 JPA 어댑터를 배선한다. */
@Configuration
class CategoryPersistenceConfiguration {

    @Bean
    ScheduleCategoryRepository scheduleCategoryRepository(ScheduleCategoryJpaRepository categories) {
        return new JpaScheduleCategoryRepository(categories);
    }
}
