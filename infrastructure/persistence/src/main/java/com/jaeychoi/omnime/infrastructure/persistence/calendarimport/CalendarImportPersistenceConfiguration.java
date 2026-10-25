package com.jaeychoi.omnime.infrastructure.persistence.calendarimport;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarAccountRepository;

/**
 * 외부 캘린더 가져오기 계정의 JPA 어댑터를 배선한다.
 *
 * <p>비밀번호를 잠그는 일은 엔티티의 {@code @Convert}가 한다 — 예전에는 어댑터가 cipher를 받아
 * 들고 다녔고, 그러면 <b>빠뜨려도 컴파일이 된다.</b> 지금은 타입이 안 맞아 컴파일이 안 된다.
 */
@Configuration
class CalendarImportPersistenceConfiguration {

    @Bean
    CalendarAccountRepository calendarAccountRepository(
            CalendarConnectionAccountJpaRepository accounts,
            NamedParameterJdbcTemplate jdbc,
            PlatformTransactionManager transactionManager) {
        return new JpaCalendarConnectionAccountRepository(accounts, jdbc, new TransactionTemplate(transactionManager));
    }
}
