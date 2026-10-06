package com.jaeychoi.omnime.infrastructure.persistence.team;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.team.Teams;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/** {@code domain:team}이 선언한 포트의 JDBC 어댑터를 배선한다. */
@Configuration
class TeamPersistenceConfiguration {

    @Bean
    Teams teams(NamedParameterJdbcTemplate jdbc, PlatformTransactionManager transactionManager, DataCipher cipher) {
        return new JdbcTeams(jdbc, new TransactionTemplate(transactionManager), cipher);
    }
}
