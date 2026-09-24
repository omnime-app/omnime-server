package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.schedule.port.ScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleMatchVectors;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleTextChanges;
import com.jaeychoi.omnime.support.common.AfterCommit;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/** {@code domain:schedule}이 선언한 포트의 JPA 어댑터를 배선한다. */
@Configuration
class SchedulePersistenceConfiguration {

    @Bean
    ScheduleRepository scheduleRepository(
            ScheduleJpaRepository schedules,
            ScheduleReminderJpaRepository reminders,
            PlatformTransactionManager transactionManager,
            AfterCommit afterCommit,
            ObjectProvider<ScheduleTextChanges> textChanges) {
        // 듣는 쪽은 부를 때 찾는다. 듣는 쪽(app:api)이 이 저장소보다 늦게 만들어져도, 아예 없어도 된다.
        return new JpaScheduleRepository(
                schedules,
                reminders,
                new TransactionTemplate(transactionManager),
                afterCommit,
                (userId, scheduleId) -> textChanges
                        .getIfAvailable(() -> ScheduleTextChanges.NONE)
                        .changed(userId, scheduleId));
    }

    @Bean
    ScheduleMatchVectors scheduleMatchVectors(NamedParameterJdbcTemplate jdbc, DataCipher cipher) {
        return new JdbcScheduleMatchVectors(jdbc, cipher);
    }

    @Bean
    ScheduleSteps scheduleSteps(ScheduleStepJpaRepository steps, PlatformTransactionManager transactionManager) {
        return new JpaScheduleSteps(steps, new TransactionTemplate(transactionManager));
    }

    @Bean
    ScheduleCompletions scheduleCompletions(ScheduleCompletionJpaRepository completions) {
        return new JpaScheduleCompletions(completions);
    }
}
