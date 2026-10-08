package com.jaeychoi.omnime.infrastructure.persistence.moderation;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.moderation.word.BannedWords;

/** {@code domain:moderation}이 선언한 포트의 JDBC 어댑터를 배선한다. */
@Configuration
class ModerationPersistenceConfiguration {

    @Bean
    BannedWords bannedWords(NamedParameterJdbcTemplate jdbc) {
        return new JdbcBannedWords(jdbc);
    }
}
