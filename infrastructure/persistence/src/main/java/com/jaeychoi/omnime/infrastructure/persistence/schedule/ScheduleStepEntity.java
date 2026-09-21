package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.schedule.model.ScheduleStep;

@Entity
@Table(name = "schedule_steps")
class ScheduleStepEntity {

    @Id
    private UUID id;

    @Column(name = "schedule_id", nullable = false)
    private UUID scheduleId;

    @Column(nullable = false)
    private String title;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "done_at")
    private OffsetDateTime doneAt;

    protected ScheduleStepEntity() {}

    private ScheduleStepEntity(UUID id, UUID scheduleId, String title, int sortOrder, OffsetDateTime doneAt) {
        this.id = id;
        this.scheduleId = scheduleId;
        this.title = title;
        this.sortOrder = sortOrder;
        this.doneAt = doneAt;
    }

    static ScheduleStepEntity from(UUID scheduleId, ScheduleStep step) {
        return new ScheduleStepEntity(step.id(), scheduleId, step.title(), step.sortOrder(), step.doneAt());
    }

    ScheduleStep toDomain() {
        return new ScheduleStep(id, title, sortOrder, doneAt);
    }
}
