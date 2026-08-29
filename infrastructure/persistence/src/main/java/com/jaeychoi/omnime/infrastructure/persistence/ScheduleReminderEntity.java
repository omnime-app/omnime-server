package com.jaeychoi.omnime.infrastructure.persistence;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "schedule_reminders")
class ScheduleReminderEntity {

    @Id
    private UUID id;

    @Column(name = "schedule_id", nullable = false)
    private UUID scheduleId;

    @Column(name = "minutes_before", nullable = false)
    private int minutesBefore;

    protected ScheduleReminderEntity() {}

    ScheduleReminderEntity(UUID scheduleId, int minutesBefore) {
        this.id = UUID.randomUUID();
        this.scheduleId = scheduleId;
        this.minutesBefore = minutesBefore;
    }

    UUID scheduleId() {
        return scheduleId;
    }

    int minutesBefore() {
        return minutesBefore;
    }
}
