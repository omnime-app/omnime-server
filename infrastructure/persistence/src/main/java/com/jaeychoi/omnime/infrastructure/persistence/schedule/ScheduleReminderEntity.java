package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 읽기 전용으로만 쓰는 엔티티다. 넣고 빼는 일은 {@link ScheduleReminderJpaRepository}의 조건부
 * 질의가 한다 — 그래야 같은 알림을 동시에 켜는 두 요청이 서로를 실패시키지 않는다.
 */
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

    UUID scheduleId() {
        return scheduleId;
    }

    int minutesBefore() {
        return minutesBefore;
    }
}
