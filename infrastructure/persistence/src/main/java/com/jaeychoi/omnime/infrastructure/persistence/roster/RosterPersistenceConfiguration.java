package com.jaeychoi.omnime.infrastructure.persistence.roster;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.ask.RosterAsks;
import com.jaeychoi.omnime.domain.roster.request.RosterRequests;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolveRuns;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwaps;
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

    @Bean
    RosterRequests rosterRequests(NamedParameterJdbcTemplate jdbc, DataCipher cipher) {
        return new JdbcRosterRequests(jdbc, cipher);
    }

    @Bean
    RosterAsks rosterAsks(NamedParameterJdbcTemplate jdbc) {
        return new JdbcRosterAsks(jdbc);
    }

    @Bean
    RosterSwaps rosterSwaps(
            NamedParameterJdbcTemplate jdbc, PlatformTransactionManager transactionManager, DataCipher cipher) {
        return new JdbcRosterSwaps(jdbc, new TransactionTemplate(transactionManager), cipher);
    }

    @Bean
    RosterSolveRuns rosterSolveRuns(NamedParameterJdbcTemplate jdbc) {
        return new JdbcRosterSolveRuns(jdbc);
    }
}
