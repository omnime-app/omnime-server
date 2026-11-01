package com.jaeychoi.omnime.infrastructure.persistence.admin.snapshot;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.admin.snapshot.OpsQueueReadings;
import com.jaeychoi.omnime.domain.admin.snapshot.OpsSnapshotHistory;

/** 운영 상태판(관리 콘솔 개편 5-1)의 DB 쪽을 배선한다. 기준 기간은 수집기가 시각으로 바꿔 넘긴다. */
@Configuration
class OpsSnapshotPersistenceConfiguration {

    @Bean
    OpsQueueReadings opsQueueReadings(JdbcTemplate jdbc) {
        return new JdbcOpsQueueReadings(jdbc);
    }

    @Bean
    OpsSnapshotHistory opsSnapshotHistory(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        return new JdbcOpsSnapshotHistory(jdbc, objectMapper);
    }
}
