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

/**
 * 하위 작업 체크 한 행 — (단계, 회차의 원래 날짜). 반복 없는 일정은 시작 날(일정 시간대) 하나다(재설계 PR-E). 쓰기는 전부 SQL 한 문장이라 엔티티는
 * 읽기에만 쓴다.
 */
@Entity
@Table(name = "schedule_step_checks")
@IdClass(ScheduleStepCheckEntity.Key.class)
class ScheduleStepCheckEntity {

    @Column(name = "schedule_id", nullable = false)
    private UUID scheduleId;

    @Id
    @Column(name = "step_id")
    private UUID stepId;

    @Id
    @Column(name = "occurrence_date")
    private LocalDate occurrenceDate;

    @Column(name = "done_at", nullable = false)
    private OffsetDateTime doneAt;

    protected ScheduleStepCheckEntity() {}

    UUID scheduleId() {
        return scheduleId;
    }

    UUID stepId() {
        return stepId;
    }

    LocalDate occurrenceDate() {
        return occurrenceDate;
    }

    OffsetDateTime doneAt() {
        return doneAt;
    }

    record Key(UUID stepId, LocalDate occurrenceDate) implements Serializable {

        Key() {
            this(null, null);
        }
    }
}
