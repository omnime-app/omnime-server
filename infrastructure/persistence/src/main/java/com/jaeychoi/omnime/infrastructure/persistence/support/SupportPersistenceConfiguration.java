package com.jaeychoi.omnime.infrastructure.persistence.support;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.support.SupportCases;
import com.jaeychoi.omnime.domain.support.decide.CaseRecipients;
import com.jaeychoi.omnime.domain.support.decide.Operators;
import com.jaeychoi.omnime.domain.support.ops.CaseDetails;
import com.jaeychoi.omnime.domain.support.reply.KnownNames;
import com.jaeychoi.omnime.domain.support.reply.ReporterMessages;

/** {@code domain:support}가 선언한 포트의 어댑터를 배선한다. */
@Configuration
class SupportPersistenceConfiguration {

    @Bean
    SupportCases supportCases(NamedParameterJdbcTemplate jdbc) {
        return new JdbcSupportCases(jdbc);
    }

    @Bean
    Operators operators(NamedParameterJdbcTemplate jdbc) {
        return new JdbcOperators(jdbc);
    }

    @Bean
    KnownNames knownNames(NamedParameterJdbcTemplate jdbc) {
        return new JdbcKnownNames(jdbc);
    }

    @Bean
    CaseRecipients caseRecipients(NamedParameterJdbcTemplate jdbc) {
        return new JdbcCaseRecipients(jdbc);
    }

    @Bean
    CaseDetails caseDetails(NamedParameterJdbcTemplate jdbc) {
        return new JdbcCaseDetails(jdbc);
    }

    @Bean
    ReporterMessages reporterMessages(NamedParameterJdbcTemplate jdbc) {
        return new JdbcReporterMessages(jdbc);
    }
}
