package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.schedule.step.ScheduleStep;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStepProgress;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleSteps;

import lombok.RequiredArgsConstructor;

/**
 * 하위 작업 목록. <b>체크는 하위 작업 체크({@code schedule_step_checks}) 한 곳에 있다</b>(재설계 PR-E 3-2) — 반복 일정은 회차(원래 날짜)마다,
 * 반복 없는 일정은 시작 날(일정 시간대) 하나다. 그래서 이 포트의 {@link ScheduleStep#doneAt}은 반복 없는 일정에서만 차고, 반복을 켜고 끄면
 * 계열 저장이 체크의 날을 옮긴다({@link JpaScheduleStepChecks#follow}).
 *
 * <p>지운 일정의 하위 작업도 읽는다(지운 일정 목록·되돌리기) — 일정 id로만 짚는다.
 */
@RequiredArgsConstructor
final class JpaScheduleSteps implements ScheduleSteps {

    /** 반복 없는 일정의 시작 날(일정 시간대). 반복 일정이면 비어 있다. 지운 일정도 읽는다(하위 작업은 일정 id로 짚는다). */
    static final String ONE_OFF_DAY =
            """
            SELECT id, (start_at AT TIME ZONE timezone)::date AS start_day FROM schedules
             WHERE id IN (:ids) AND COALESCE(recurrence_rule, 'NONE') = 'NONE'
            """;

    private final ScheduleStepJpaRepository steps;
    private final ScheduleStepCheckJpaRepository checks;
    private final TransactionTemplate transactionTemplate;
    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public List<ScheduleStep> of(UUID scheduleId) {
        List<ScheduleStepEntity> rows = steps.findAllByScheduleIdOrderBySortOrderAsc(scheduleId);
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<UUID, OffsetDateTime> done = oneOffDay(scheduleId)
                .map(day -> checks.findAllByScheduleIdAndOccurrenceDate(scheduleId, day).stream()
                        .collect(Collectors.toMap(ScheduleStepCheckEntity::stepId, ScheduleStepCheckEntity::doneAt)))
                .orElse(Map.of());
        return rows.stream().map(row -> row.toDomain(done.get(row.id()))).toList();
    }

    /**
     * 목록을 맞추는 일이 <b>한 단위여야 한다.</b> 중간에 끊기면 단계가 사라진 채로 남는다 — 사용자가 순서만 바꾸려다 다섯 줄을 잃는다.
     *
     * <p>남은 줄(id를 물려받은 줄)은 그 자리에서 고친다 — 지우고 다시 넣으면 그 줄의 체크가 외래 키(CASCADE)로 함께 사라진다. 빠진 줄은 지우고(체크도
     * 함께), 새 줄은 넣는다. 반복 없는 일정은 줄마다의 해낸 때를 시작 날 체크로 맞춘다. 반복 일정의 체크는 회차마다라 여기서 건드리지 않는다.
     */
    @Override
    public void replace(UUID scheduleId, List<ScheduleStep> replacement) {
        transactionTemplate.executeWithoutResult(status -> {
            lock(scheduleId);
            List<UUID> kept = replacement.stream().map(ScheduleStep::id).toList();
            if (kept.isEmpty()) {
                steps.deleteAllForSchedule(scheduleId);
                return;
            }
            steps.deleteAllExcept(scheduleId, kept);
            steps.stepAsideSortOrders(scheduleId);
            Map<UUID, ScheduleStepEntity> existing = steps.findAllByScheduleIdOrderBySortOrderAsc(scheduleId).stream()
                    .collect(Collectors.toMap(ScheduleStepEntity::id, Function.identity()));
            for (ScheduleStep step : replacement) {
                ScheduleStepEntity row = existing.get(step.id());
                if (row == null) {
                    steps.save(ScheduleStepEntity.from(scheduleId, step));
                } else {
                    row.apply(step);
                    steps.save(row);
                }
            }
            steps.flush();
            Optional<LocalDate> day = oneOffDay(scheduleId);
            if (day.isEmpty()) {
                return;
            }
            for (ScheduleStep step : replacement) {
                if (step.doneAt() == null) {
                    checks.deleteRow(scheduleId, step.id(), day.get());
                } else {
                    checks.put(scheduleId, step.id(), day.get(), step.doneAt().toInstant());
                }
            }
        });
    }

    /** 반복 없는 일정의 체크 — 시작 날의 체크를 적거나 지운다. 반복 일정은 부르는 쪽이 회차 체크({@code ScheduleStepChecks})로 간다. */
    @Override
    public int setDone(UUID scheduleId, UUID stepId, Instant doneAt) {
        Integer changed = transactionTemplate.execute(status -> {
            lock(scheduleId);
            // 일정까지 확인한다 — 단계 id만으로 고치면 남의 단계를 번호만 알아내 건드릴 수 있다.
            if (steps.findById(stepId)
                    .filter(step -> scheduleId.equals(step.scheduleId()))
                    .isEmpty()) {
                return 0;
            }
            LocalDate day = oneOffDay(scheduleId).orElseGet(() -> startDay(scheduleId));
            if (doneAt == null) {
                checks.deleteRow(scheduleId, stepId, day);
            } else {
                checks.put(scheduleId, stepId, day, doneAt);
            }
            return 1;
        });
        return changed == null ? 0 : changed;
    }

    /** 일정마다의 자문 잠금(advisory lock) — 행을 잠그지 않아 일정 수정과 다투지 않는다. 트랜잭션이 끝나면 풀린다. */
    @Override
    public void lock(UUID scheduleId) {
        steps.lockSchedule(scheduleId.toString());
    }

    /** 단계 수와, 반복 없는 일정의 해낸 수(시작 날의 체크). 반복 일정의 해낸 수는 회차마다라 0이다. 목록 하나에 조회 둘이다. */
    @Override
    public Map<UUID, ScheduleStepProgress> progressOf(Collection<UUID> scheduleIds) {
        Map<UUID, ScheduleStepProgress> progress = new HashMap<>();
        if (scheduleIds.isEmpty()) {
            return progress;
        }
        Map<UUID, LocalDate> days = oneOffDays(scheduleIds);
        Map<UUID, Integer> totals = new HashMap<>();
        jdbc.query(
                "SELECT schedule_id, COUNT(*) AS total FROM schedule_steps WHERE schedule_id IN (:ids) GROUP BY schedule_id",
                new MapSqlParameterSource("ids", Set.copyOf(scheduleIds)),
                rs -> {
                    totals.put(rs.getObject("schedule_id", UUID.class), rs.getInt("total"));
                });
        Map<UUID, Integer> done = new HashMap<>();
        if (!days.isEmpty()) {
            jdbc.query(
                    """
                    SELECT k.schedule_id, k.occurrence_date FROM schedule_step_checks k
                     WHERE k.schedule_id IN (:ids)
                    """,
                    new MapSqlParameterSource("ids", days.keySet()),
                    rs -> {
                        UUID id = rs.getObject("schedule_id", UUID.class);
                        if (rs.getObject("occurrence_date", LocalDate.class).equals(days.get(id))) {
                            done.merge(id, 1, Integer::sum);
                        }
                    });
        }
        totals.forEach((id, total) -> progress.put(id, new ScheduleStepProgress(total, done.getOrDefault(id, 0))));
        return progress;
    }

    private Optional<LocalDate> oneOffDay(UUID scheduleId) {
        return Optional.ofNullable(oneOffDays(List.of(scheduleId)).get(scheduleId));
    }

    private Map<UUID, LocalDate> oneOffDays(Collection<UUID> scheduleIds) {
        Map<UUID, LocalDate> days = new HashMap<>();
        jdbc.query(ONE_OFF_DAY, new MapSqlParameterSource("ids", Set.copyOf(scheduleIds)), rs -> {
            days.put(rs.getObject("id", UUID.class), rs.getObject("start_day", LocalDate.class));
        });
        return days;
    }

    /** 반복 일정의 시작 날 — 날짜 없이 온 옛 체크의 자리(부르는 쪽은 반복 일정이면 회차 체크로 가므로 거의 오지 않는다). */
    private LocalDate startDay(UUID scheduleId) {
        return jdbc.queryForObject(
                "SELECT (start_at AT TIME ZONE timezone)::date FROM schedules WHERE id = :id",
                new MapSqlParameterSource("id", scheduleId),
                LocalDate.class);
    }
}
