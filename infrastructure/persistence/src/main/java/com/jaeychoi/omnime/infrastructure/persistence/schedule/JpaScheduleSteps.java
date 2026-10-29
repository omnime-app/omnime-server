package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.schedule.step.ScheduleStep;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStepProgress;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleSteps;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
final class JpaScheduleSteps implements ScheduleSteps {

    private final ScheduleStepJpaRepository steps;
    private final ScheduleStepCheckJpaRepository checks;
    private final TransactionTemplate transactionTemplate;

    @Override
    public List<ScheduleStep> of(UUID scheduleId) {
        return steps.findAllByScheduleIdOrderBySortOrderAsc(scheduleId).stream()
                .map(ScheduleStepEntity::toDomain)
                .toList();
    }

    /**
     * 지우고 다시 쓰는 일이 <b>한 단위여야 한다.</b> 중간에 끊기면 단계가 사라진 채로 남는다 — 사용자가
     * 순서만 바꾸려다 다섯 줄을 잃는다.
     *
     * <p>새 목록에 없는 줄의 회차 체크({@code schedule_step_checks})도 같은 단위에서 지운다. 남은 줄은 id를 물려받아
     * 체크가 그대로 산다 — 체크 표에 외래 키가 없는 까닭이다.
     */
    @Override
    public void replace(UUID scheduleId, List<ScheduleStep> replacement) {
        transactionTemplate.executeWithoutResult(status -> {
            lock(scheduleId);
            steps.deleteAllForSchedule(scheduleId);
            steps.saveAll(replacement.stream()
                    .map(step -> ScheduleStepEntity.from(scheduleId, step))
                    .toList());
            List<UUID> kept = replacement.stream().map(ScheduleStep::id).toList();
            if (kept.isEmpty()) {
                checks.deleteAllOf(scheduleId);
            } else {
                checks.deleteAllExcept(scheduleId, kept);
            }
        });
    }

    @Override
    public int setDone(UUID scheduleId, UUID stepId, Instant doneAt) {
        // **엔티티가 든 타입으로 맞춰 넘긴다.** 도메인은 시점을 Instant로 말하고 컬럼은
        // OffsetDateTime으로 매핑돼 있는데, 그대로 넘기면 하이버네이트가 파라미터 타입이 다르다며
        // 질의를 거절한다 — 체크가 늘 실패하던 자리다.
        Integer changed = transactionTemplate.execute(status -> {
            lock(scheduleId);
            return steps.setDone(scheduleId, stepId, doneAt == null ? null : doneAt.atOffset(ZoneOffset.UTC));
        });
        return changed == null ? 0 : changed;
    }

    /** 일정마다의 자문 잠금(advisory lock) — 행을 잠그지 않아 일정 수정과 다투지 않는다. 트랜잭션이 끝나면 풀린다. */
    @Override
    public void lock(UUID scheduleId) {
        steps.lockSchedule(scheduleId.toString());
    }

    @Override
    public Map<UUID, ScheduleStepProgress> progressOf(Collection<UUID> scheduleIds) {
        return steps.findProgress(scheduleIds).stream()
                .collect(Collectors.toMap(
                        row -> (UUID) row[0],
                        row -> new ScheduleStepProgress(((Number) row[1]).intValue(), ((Number) row[2]).intValue())));
    }
}
