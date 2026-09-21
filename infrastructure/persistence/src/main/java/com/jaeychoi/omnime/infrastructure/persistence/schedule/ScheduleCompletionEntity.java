package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

@Entity
@Table(name = "schedule_completions")
@IdClass(ScheduleCompletionEntity.Key.class)
class ScheduleCompletionEntity {

    @Id
    @Column(name = "schedule_id")
    private UUID scheduleId;

    @Id
    @Column(name = "occurred_on")
    private LocalDate occurredOn;

    @Column(name = "completed_at", nullable = false)
    private OffsetDateTime completedAt;

    protected ScheduleCompletionEntity() {}

    record Key(UUID scheduleId, LocalDate occurredOn) implements Serializable {

        Key() {
            this(null, null);
        }
    }
}
