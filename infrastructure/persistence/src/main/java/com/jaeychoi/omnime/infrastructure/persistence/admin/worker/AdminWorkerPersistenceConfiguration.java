package com.jaeychoi.omnime.infrastructure.persistence.admin.worker;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.worker.WorkerRunRepository;

/** 운영 상태판의 워커 표(worker_runs·worker_run_failures) 어댑터를 배선한다. */
@Configuration
class AdminWorkerPersistenceConfiguration {

    @Bean
    WorkerRunRepository workerRunRepository(NamedParameterJdbcTemplate jdbc) {
        return new JdbcWorkerRunRepository(jdbc);
    }
}
