package com.jaeychoi.omnime.infrastructure.persistence.admin.queue;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.queue.OpsQueueRepository;

/** 운영 상태판의 큐 목록 어댑터를 배선한다. */
@Configuration
class AdminQueuePersistenceConfiguration {

    @Bean
    OpsQueueRepository opsQueueRepository(NamedParameterJdbcTemplate jdbc) {
        return new JdbcOpsQueues(jdbc);
    }
}
