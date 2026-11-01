package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.util.Optional;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleSeriesSplits;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStep;
import com.jaeychoi.omnime.support.common.UuidV7;

import lombok.RequiredArgsConstructor;

/**
 * 계열 쪼개기를 한 트랜잭션으로 쓴다. 일정의 저장·수정은 계열 저장소({@link ScheduleRepository})를 거친다 — 알림·의미
 * 벡터·회차 예외 정리가 다른 저장 길과 같게 따라온다. 바깥 트랜잭션에 저장소의 트랜잭션이 합류한다.
 */
@RequiredArgsConstructor
final class JpaScheduleSeriesSplits implements ScheduleSeriesSplits {

    private final ScheduleRepository schedules;
    private final ScheduleOccurrenceOverrideJpaRepository overrides;
    /** 완료·사람마다 체크({@code schedule_checks}) — 그날이거나 뒤인 회차의 것은 새 계열로 옮긴다. */
    private final NamedParameterJdbcTemplate jdbc;

    private final ScheduleStepJpaRepository steps;
    private final ScheduleStepCheckJpaRepository stepChecks;
    private final JpaScheduleOccurrenceOverrides occurrenceOverrides;
    private final TransactionTemplate transactionTemplate;

    @Override
    public Split apply(SeriesSplit plan) {
        Schedule before = plan.before();
        return transactionTemplate.execute(status -> {
            Schedule next = schedules.save(plan.next());
            overrides.moveFrom(before.id(), plan.from(), next.id());
            // 완료(혼자 하는 일정)와 함께하는 챌린지의 사람마다 체크가 같은 표다 — 둘 다 그 회차들을 따라 새 계열로 간다.
            jdbc.update(
                    "UPDATE schedule_checks SET schedule_id = :to WHERE schedule_id = :from AND occurred_on >= :fromDate",
                    new MapSqlParameterSource("to", next.id())
                            .addValue("from", before.id())
                            .addValue("fromDate", plan.from()));
            copySteps(before, next, plan.from());
            // 계획을 세운 뒤 옛 계열의 규칙이 바뀌었으면 그 계획은 틀렸다. 진 쪽이 다시 읽고 다시 시도한다.
            Schedule ended = schedules
                    .update(before.id(), before.userId(), current -> {
                        if (!OccurrenceOverrides.sameRule(current, before)) {
                            throw new ObjectOptimisticLockingFailureException(ScheduleEntity.class, before.id());
                        }
                        return current.applying(endingAt(plan.ended()));
                    })
                    .orElseThrow(() -> new ObjectOptimisticLockingFailureException(ScheduleEntity.class, before.id()));
            // 옮겨 온 예외를 새 계열의 규칙으로 맞춘다. 본문이 요일·주기를 바꿨으면 새 규칙에 없는 날짜의 예외가 빠진다.
            occurrenceOverrides.follow(before.userId(), before, next);
            return new Split(Optional.of(ended), next);
        });
    }

    /**
     * 하위 작업 목록(제목·순서)은 새 계열에도 같게 둔다. 줄 id는 새로 만들고, 그날이거나 뒤인 회차의 체크를 새 줄로
     * 옮긴다 — 사용자에게는 보이는 차이가 없다.
     */
    private void copySteps(Schedule before, Schedule next, java.time.LocalDate from) {
        for (ScheduleStep step : steps.findAllByScheduleIdOrderBySortOrderAsc(before.id()).stream()
                .map(row -> row.toDomain(null))
                .toList()) {
            ScheduleStep copy = new ScheduleStep(UuidV7.generate(), step.title(), step.sortOrder(), null);
            steps.saveAndFlush(ScheduleStepEntity.from(next.id(), copy));
            stepChecks.moveFrom(before.id(), step.id(), from, next.id(), copy.id());
        }
    }

    private static ScheduleUpdate endingAt(Schedule ended) {
        return new ScheduleUpdate(
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                false,
                null,
                null,
                ended.recurrenceEndAt(),
                false);
    }
}
