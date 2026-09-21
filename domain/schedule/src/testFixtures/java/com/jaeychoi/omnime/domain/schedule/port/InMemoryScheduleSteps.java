package com.jaeychoi.omnime.domain.schedule.port;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.schedule.model.ScheduleStep;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleStepProgress;

/** 테스트 전용 인메모리 구현. */
public final class InMemoryScheduleSteps implements ScheduleSteps {

    private final Map<UUID, List<ScheduleStep>> stored = new ConcurrentHashMap<>();

    @Override
    public List<ScheduleStep> of(UUID scheduleId) {
        return stored.getOrDefault(scheduleId, List.of()).stream()
                .sorted(Comparator.comparingInt(ScheduleStep::sortOrder))
                .toList();
    }

    @Override
    public void replace(UUID scheduleId, List<ScheduleStep> replacement) {
        stored.put(scheduleId, new ArrayList<>(replacement));
    }

    @Override
    public int setDone(UUID scheduleId, UUID stepId, Instant doneAt) {
        List<ScheduleStep> steps = stored.get(scheduleId);
        if (steps == null) {
            return 0;
        }
        for (int index = 0; index < steps.size(); index++) {
            ScheduleStep step = steps.get(index);
            if (step.id().equals(stepId)) {
                steps.set(
                        index,
                        new ScheduleStep(
                                step.id(),
                                step.title(),
                                step.sortOrder(),
                                doneAt == null ? null : OffsetDateTime.ofInstant(doneAt, ZoneOffset.UTC)));
                return 1;
            }
        }
        return 0;
    }

    @Override
    public Map<UUID, ScheduleStepProgress> progressOf(Collection<UUID> scheduleIds) {
        return scheduleIds.stream().filter(stored::containsKey).collect(Collectors.toMap(id -> id, id -> {
            List<ScheduleStep> steps = stored.get(id);
            return new ScheduleStepProgress(steps.size(), (int)
                    steps.stream().filter(ScheduleStep::isDone).count());
        }));
    }
}
