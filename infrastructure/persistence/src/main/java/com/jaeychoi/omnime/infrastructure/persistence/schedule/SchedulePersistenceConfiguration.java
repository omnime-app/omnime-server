package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleSeriesSplits;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleMatchVectors;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleTextChanges;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleSteps;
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
            ObjectProvider<ScheduleTextChanges> textChanges,
            ScheduleOccurrenceOverrideJpaRepository overrides) {
        // 듣는 쪽은 부를 때 찾는다. 듣는 쪽(app:api)이 이 저장소보다 늦게 만들어져도, 아예 없어도 된다.
        return new JpaScheduleRepository(
                schedules,
                reminders,
                new TransactionTemplate(transactionManager),
                afterCommit,
                (userId, scheduleId) -> textChanges
                        .getIfAvailable(() -> ScheduleTextChanges.NONE)
                        .changed(userId, scheduleId),
                occurrenceOverrides(overrides, schedules, reminders, transactionManager));
    }

    @Bean
    ScheduleOccurrenceOverrides scheduleOccurrenceOverrides(
            ScheduleOccurrenceOverrideJpaRepository overrides,
            ScheduleJpaRepository schedules,
            ScheduleReminderJpaRepository reminders,
            PlatformTransactionManager transactionManager) {
        return occurrenceOverrides(overrides, schedules, reminders, transactionManager);
    }

    @Bean
    ScheduleSeriesSplits scheduleSeriesSplits(
            ScheduleRepository scheduleRepository,
            ScheduleOccurrenceOverrideJpaRepository overrides,
            ScheduleCompletionJpaRepository completions,
            ScheduleStepJpaRepository steps,
            ScheduleJpaRepository schedules,
            ScheduleReminderJpaRepository reminders,
            PlatformTransactionManager transactionManager) {
        return new JpaScheduleSeriesSplits(
                scheduleRepository,
                overrides,
                completions,
                steps,
                occurrenceOverrides(overrides, schedules, reminders, transactionManager),
                new TransactionTemplate(transactionManager));
    }

    /** 계열 저장소와 회차 예외 포트가 같은 어댑터를 쓴다. 상태가 없어 둘이 따로 만들어도 같다. */
    private static JpaScheduleOccurrenceOverrides occurrenceOverrides(
            ScheduleOccurrenceOverrideJpaRepository overrides,
            ScheduleJpaRepository schedules,
            ScheduleReminderJpaRepository reminders,
            PlatformTransactionManager transactionManager) {
        return new JpaScheduleOccurrenceOverrides(
                overrides, schedules, reminders, new TransactionTemplate(transactionManager));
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
