package com.jaeychoi.omnime.infrastructure.persistence.holiday;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.holiday.HolidayRepository;
import com.jaeychoi.omnime.domain.holiday.HolidayRuleRepository;
import com.jaeychoi.omnime.domain.holiday.HolidayYearCoverageRepository;

/** {@code domain:holiday}가 선언한 포트의 JPA 어댑터를 배선한다. */
@Configuration
class HolidayPersistenceConfiguration {

    /** 저장이 유니크 키로 충돌을 판정하는 네이티브 upsert라 트랜잭션을 명시해야 한다. */
    @Bean
    HolidayRepository holidayRepository(HolidayJpaRepository holidays, PlatformTransactionManager transactionManager) {
        return new JpaHolidayRepository(holidays, new TransactionTemplate(transactionManager));
    }

    /** 규칙은 열 몇 행뿐이고 읽기만 한다. */
    @Bean
    HolidayRuleRepository holidayRuleRepository(HolidayRuleJpaRepository rules) {
        return new JpaHolidayRuleRepository(rules);
    }

    @Bean
    HolidayYearCoverageRepository holidayYearCoverageRepository(
            HolidayYearCoverageJpaRepository coverage, PlatformTransactionManager transactionManager) {
        return new JpaHolidayYearCoverageRepository(coverage, new TransactionTemplate(transactionManager));
    }
}
