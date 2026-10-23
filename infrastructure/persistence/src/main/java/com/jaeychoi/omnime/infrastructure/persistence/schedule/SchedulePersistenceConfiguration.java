package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.schedule.block.BlockPairQueries;
import com.jaeychoi.omnime.domain.schedule.course.CourseStops;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleSeriesSplits;
import com.jaeychoi.omnime.domain.schedule.port.ExternalCalendarPairs;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleMatchVectors;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleTextChanges;
import com.jaeychoi.omnime.domain.schedule.sharing.JoinedScheduleQueries;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLinks;
import com.jaeychoi.omnime.domain.schedule.sharing.manage.MySharing;
import com.jaeychoi.omnime.domain.schedule.sharing.together.TogetherLedger;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStepChecks;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.handover.TeamScheduleOwners;
import com.jaeychoi.omnime.domain.schedule.team.list.TeamScheduleQueries;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TimePolls;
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
            ScheduleOccurrenceOverrideJpaRepository overrides,
            ScheduleStepCheckJpaRepository stepChecks,
            ScheduleStepJpaRepository steps,
            CourseStopJpaRepository courseStops) {
        // 듣는 쪽은 부를 때 찾는다. 듣는 쪽(app:api)이 이 저장소보다 늦게 만들어져도, 아예 없어도 된다.
        return new JpaScheduleRepository(
                schedules,
                reminders,
                new TransactionTemplate(transactionManager),
                afterCommit,
                new ScheduleTextChanges() {
                    @Override
                    public void changed(UUID userId, UUID scheduleId) {
                        textChanges
                                .getIfAvailable(() -> ScheduleTextChanges.NONE)
                                .changed(userId, scheduleId);
                    }

                    @Override
                    public void changedAll(UUID userId, Collection<UUID> scheduleIds) {
                        textChanges
                                .getIfAvailable(() -> ScheduleTextChanges.NONE)
                                .changedAll(userId, scheduleIds);
                    }
                },
                seriesFollowers(
                        occurrenceOverrides(overrides, schedules, reminders, transactionManager),
                        new JpaScheduleStepChecks(stepChecks, steps, schedules),
                        new JpaCourseStops(courseStops, new TransactionTemplate(transactionManager))));
    }

    /**
     * 계열 저장을 따라가는 것들 — 회차 예외 정리와, 반복을 켜고 끌 때 하위 작업 체크 옮겨 담기. 모두 계열을 저장하는
     * 트랜잭션 안에서 돈다.
     */
    static JpaScheduleRepository.SeriesOverrides seriesFollowers(
            JpaScheduleOccurrenceOverrides overrides, JpaScheduleStepChecks stepChecks) {
        return seriesFollowers(overrides, stepChecks, null);
    }

    /** 여기에 코스의 날 옮기기가 더해진다 — 여정을 통째로 옮기면 코스도 같은 트랜잭션에서 옮긴다. */
    static JpaScheduleRepository.SeriesOverrides seriesFollowers(
            JpaScheduleOccurrenceOverrides overrides, JpaScheduleStepChecks stepChecks, JpaCourseStops courseStops) {
        return new JpaScheduleRepository.SeriesOverrides() {
            @Override
            public Map<UUID, OccurrenceOverrides> of(Collection<UUID> scheduleIds) {
                return overrides.of(scheduleIds);
            }

            @Override
            public void follow(UUID userId, Schedule before, Schedule after) {
                overrides.follow(userId, before, after);
                stepChecks.follow(userId, before, after);
                if (courseStops != null) {
                    courseStops.follow(before, after);
                }
            }
        };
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
    CourseStops courseStops(CourseStopJpaRepository courseStops, PlatformTransactionManager transactionManager) {
        return new JpaCourseStops(courseStops, new TransactionTemplate(transactionManager));
    }

    @Bean
    ScheduleStepChecks scheduleStepChecks(
            ScheduleStepCheckJpaRepository stepChecks,
            ScheduleStepJpaRepository steps,
            ScheduleJpaRepository schedules) {
        return new JpaScheduleStepChecks(stepChecks, steps, schedules);
    }

    @Bean
    ScheduleSeriesSplits scheduleSeriesSplits(
            ScheduleRepository scheduleRepository,
            ScheduleOccurrenceOverrideJpaRepository overrides,
            ScheduleCompletionJpaRepository completions,
            ScheduleStepJpaRepository steps,
            ScheduleStepCheckJpaRepository stepChecks,
            ScheduleJpaRepository schedules,
            ScheduleReminderJpaRepository reminders,
            PlatformTransactionManager transactionManager) {
        return new JpaScheduleSeriesSplits(
                scheduleRepository,
                overrides,
                completions,
                steps,
                stepChecks,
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

    /** 함께하는 사람과 마지막 수정. 일정 엔티티의 {@code @Version}을 건드리지 않도록 SQL로 쓴다. */
    /**
     * 함께하는 일정의 목록 읽기. 읽기만 하므로 저장을 따라가는 것들(커밋 뒤 알림, 회차 예외 정리)은 붙이지 않은 어댑터를
     * 쓴다.
     */
    @Bean
    JoinedScheduleQueries joinedScheduleQueries(
            ScheduleJpaRepository schedules,
            ScheduleReminderJpaRepository reminders,
            PlatformTransactionManager transactionManager) {
        return new JpaJoinedScheduleQueries(
                new JpaScheduleRepository(schedules, reminders, new TransactionTemplate(transactionManager)));
    }

    @Bean
    TogetherLedger togetherLedger(NamedParameterJdbcTemplate jdbc) {
        return new JdbcTogetherLedger(jdbc);
    }

    @Bean
    ScheduleMembers scheduleMembers(NamedParameterJdbcTemplate jdbc, PlatformTransactionManager transactionManager) {
        return new JdbcScheduleMembers(jdbc, new TransactionTemplate(transactionManager));
    }

    @Bean
    TeamScheduleRecords teamScheduleRecords(
            NamedParameterJdbcTemplate jdbc, PlatformTransactionManager transactionManager) {
        return new JdbcTeamScheduleRecords(jdbc, new TransactionTemplate(transactionManager));
    }

    @Bean
    TeamScheduleOwners teamScheduleOwners(NamedParameterJdbcTemplate jdbc) {
        return new JdbcTeamScheduleOwners(jdbc);
    }

    @Bean
    TeamScheduleQueries teamScheduleQueries(NamedParameterJdbcTemplate jdbc) {
        return new JdbcTeamScheduleQueries(jdbc);
    }

    /** 차단하는 두 사람 사이의 일정·요청·조율을 찾고 닫는다. */
    @Bean
    BlockPairQueries blockPairQueries(NamedParameterJdbcTemplate jdbc) {
        return new JdbcBlockPairQueries(jdbc);
    }

    /** 시간 투표. 이름·장소·메모는 잠가 둔다. 여러 표에 걸친 쓰기는 부르는 쪽 트랜잭션에 든다(없으면 자기 것을 연다). */
    @Bean
    TimePolls timePolls(
            NamedParameterJdbcTemplate jdbc, PlatformTransactionManager transactionManager, DataCipher cipher) {
        return new JdbcTimePolls(jdbc, new TransactionTemplate(transactionManager), cipher);
    }

    @Bean
    ShareLinks shareLinks(
            NamedParameterJdbcTemplate jdbc, PlatformTransactionManager transactionManager, DataCipher cipher) {
        return new JdbcShareLinks(jdbc, new TransactionTemplate(transactionManager), cipher);
    }

    @Bean
    MySharing mySharing(NamedParameterJdbcTemplate jdbc, PlatformTransactionManager transactionManager) {
        return new JdbcMySharing(jdbc, new TransactionTemplate(transactionManager));
    }

    /** 짝 정리는 잠그고 읽고 지우고 푸는 여러 문장이라 트랜잭션을 명시한다. 부르는 쪽에 트랜잭션이 있으면 그 안에 든다. */
    @Bean
    ExternalCalendarPairs externalCalendarPairs(
            NamedParameterJdbcTemplate jdbc, PlatformTransactionManager transactionManager) {
        return new JdbcExternalCalendarPairs(jdbc, new TransactionTemplate(transactionManager));
    }

    @Bean
    ScheduleMatchVectors scheduleMatchVectors(NamedParameterJdbcTemplate jdbc, DataCipher cipher) {
        return new JdbcScheduleMatchVectors(jdbc, cipher);
    }

    @Bean
    ScheduleSteps scheduleSteps(
            ScheduleStepJpaRepository steps,
            ScheduleStepCheckJpaRepository stepChecks,
            PlatformTransactionManager transactionManager) {
        return new JpaScheduleSteps(steps, stepChecks, new TransactionTemplate(transactionManager));
    }

    @Bean
    ScheduleCompletions scheduleCompletions(ScheduleCompletionJpaRepository completions) {
        return new JpaScheduleCompletions(completions);
    }
}
