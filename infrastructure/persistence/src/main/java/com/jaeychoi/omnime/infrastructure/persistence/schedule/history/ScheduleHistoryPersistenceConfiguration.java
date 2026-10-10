package com.jaeychoi.omnime.infrastructure.persistence.schedule.history;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.schedule.history.ScheduleEditHistory;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/** 일정 수정 기록의 어댑터를 배선한다. */
@Configuration
class ScheduleHistoryPersistenceConfiguration {

    @Bean
    ScheduleEditHistory scheduleEditHistory(NamedParameterJdbcTemplate jdbc, DataCipher cipher) {
        return new JdbcScheduleEditHistory(jdbc, cipher);
    }
}
