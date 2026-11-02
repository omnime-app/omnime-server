package com.jaeychoi.omnime.infrastructure.persistence.admin.inbox;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.inbox.InboxRepository;

/** 콘솔 처리함(문의·신고 운영 건 목록) 어댑터를 배선한다. */
@Configuration
class AdminInboxPersistenceConfiguration {

    @Bean
    InboxRepository inboxRepository(NamedParameterJdbcTemplate jdbc) {
        return new JdbcInbox(jdbc);
    }
}
