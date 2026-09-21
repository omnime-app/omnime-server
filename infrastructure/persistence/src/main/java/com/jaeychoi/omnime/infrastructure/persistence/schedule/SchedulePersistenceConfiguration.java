package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.schedule.port.ScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleSteps;

/** {@code domain:schedule}이 선언한 포트의 JPA 어댑터를 배선한다. */
@Configuration
class SchedulePersistenceConfiguration {

    @Bean
    ScheduleRepository scheduleRepository(
            ScheduleJpaRepository schedules,
            ScheduleReminderJpaRepository reminders,
            PlatformTransactionManager transactionManager) {
        return new JpaScheduleRepository(schedules, reminders, new TransactionTemplate(transactionManager));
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
