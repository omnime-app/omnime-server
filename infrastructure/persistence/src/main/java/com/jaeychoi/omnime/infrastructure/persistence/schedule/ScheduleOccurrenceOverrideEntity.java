package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedText;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedTextConverter;

/**
 * 회차 예외 한 행. 키는 (일정, 원래 날짜)다. 이름·장소는 일정의 제목·장소와 같은 열쇠로 잠근다 — 타입이
 * {@link SealedText}인 것은 여기에 질의를 걸 수 없게 하려는 것이다({@code ScheduleEntity}와 같은 까닭).
 */
@Entity
@Table(name = "schedule_occurrence_overrides")
@IdClass(ScheduleOccurrenceOverrideEntity.Key.class)
class ScheduleOccurrenceOverrideEntity {

    @Id
    @Column(name = "schedule_id")
    private UUID scheduleId;

    @Id
    @Column(name = "occurrence_date")
    private LocalDate occurrenceDate;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private boolean cancelled;

    @Column(name = "start_at")
    private OffsetDateTime startAt;

    @Column(name = "end_at")
    private OffsetDateTime endAt;

    @Column(name = "all_day")
    private Boolean allDay;

    @Convert(converter = SealedTextConverter.class)
    @Column(name = "title_enc")
    private SealedText titleEnc;

    @Convert(converter = SealedTextConverter.class)
    @Column(name = "location_enc")
    private SealedText locationEnc;

    @Column(name = "updated_at", insertable = false)
    private OffsetDateTime updatedAt;

    protected ScheduleOccurrenceOverrideEntity() {}

    private ScheduleOccurrenceOverrideEntity(UUID scheduleId, UUID userId, OccurrenceOverride override) {
        this.scheduleId = scheduleId;
        this.occurrenceDate = override.date();
        this.userId = userId;
        apply(override);
    }

    static ScheduleOccurrenceOverrideEntity of(UUID scheduleId, UUID userId, OccurrenceOverride override) {
        return new ScheduleOccurrenceOverrideEntity(scheduleId, userId, override);
    }

    /** 같은 날짜의 예외를 새 값으로 덮는다. 날짜(키)는 바뀌지 않는다. */
    void apply(OccurrenceOverride override) {
        this.cancelled = override.cancelled();
        this.startAt = override.startAt();
        this.endAt = override.endAt();
        this.allDay = override.allDay();
        this.titleEnc = override.title() == null ? null : SealedText.of(override.title());
        this.locationEnc = override.location() == null ? null : SealedText.of(override.location());
    }

    @PreUpdate
    void touch() {
        this.updatedAt = OffsetDateTime.now();
    }

    OccurrenceOverride toDomain() {
        return new OccurrenceOverride(
                occurrenceDate,
                cancelled,
                startAt,
                endAt,
                allDay,
                SealedText.textOf(titleEnc),
                SealedText.textOf(locationEnc));
    }

    UUID scheduleId() {
        return scheduleId;
    }

    LocalDate occurrenceDate() {
        return occurrenceDate;
    }

    record Key(UUID scheduleId, LocalDate occurrenceDate) implements Serializable {

        Key() {
            this(null, null);
        }
    }
}
