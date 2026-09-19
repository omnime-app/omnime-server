package com.jaeychoi.omnime.infrastructure.persistence.calendarimport;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarAccountRepository;
import com.jaeychoi.omnime.domain.integration.connection.SecretCipher;

/** 외부 캘린더 가져오기 계정의 JPA 어댑터를 배선한다. 암호화는 연동 토큰과 같은 {@link SecretCipher}다. */
@Configuration
class CalendarImportPersistenceConfiguration {

    @Bean
    CalendarAccountRepository calendarAccountRepository(
            CalendarImportAccountJpaRepository accounts,
            SecretCipher cipher,
            PlatformTransactionManager transactionManager) {
        return new JpaCalendarAccountRepository(accounts, cipher, new TransactionTemplate(transactionManager));
    }
}
