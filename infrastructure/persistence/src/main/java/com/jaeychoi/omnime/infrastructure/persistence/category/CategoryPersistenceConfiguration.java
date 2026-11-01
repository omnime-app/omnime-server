package com.jaeychoi.omnime.infrastructure.persistence.category;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.category.SharedCategoryColors;
import com.jaeychoi.omnime.domain.category.shift.CategoryShiftTypes;

/** {@code domain:category}가 선언한 포트의 어댑터를 배선한다. */
@Configuration
class CategoryPersistenceConfiguration {

    @Bean
    ScheduleCategoryRepository scheduleCategoryRepository(
            ScheduleCategoryJpaRepository categories,
            NamedParameterJdbcTemplate jdbc,
            PlatformTransactionManager transactionManager) {
        return new JpaScheduleCategoryRepository(categories, jdbc, new TransactionTemplate(transactionManager));
    }

    @Bean
    CategoryShiftTypes categoryShiftTypes(
            NamedParameterJdbcTemplate jdbc, PlatformTransactionManager transactionManager) {
        return new JdbcCategoryShiftTypes(jdbc, new TransactionTemplate(transactionManager));
    }

    @Bean
    SharedCategoryColors sharedCategoryColors(NamedParameterJdbcTemplate jdbc) {
        return new JdbcSharedCategoryColors(jdbc);
    }
}
