package com.jaeychoi.omnime.infrastructure.persistence.roster;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplates;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/** {@code domain:roster}가 선언한 포트의 JDBC 어댑터를 배선한다. */
@Configuration
class RosterPersistenceConfiguration {

    @Bean
    RosterTemplates rosterTemplates(NamedParameterJdbcTemplate jdbc, DataCipher cipher) {
        return new JdbcRosterTemplates(jdbc, cipher);
    }

    @Bean
    Rosters rosters(NamedParameterJdbcTemplate jdbc, PlatformTransactionManager transactionManager, DataCipher cipher) {
        return new JdbcRosters(jdbc, new TransactionTemplate(transactionManager), cipher);
    }
}
