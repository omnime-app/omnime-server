package com.jaeychoi.omnime.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.schedule.Schedule;
import com.jaeychoi.omnime.domain.schedule.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.ScheduleSource;
import com.jaeychoi.omnime.domain.schedule.ScheduleStatus;

/**
 * {@code recurrence_rule}/{@code recurrence_end_at}은 이 어댑터가 아직 읽거나 쓰지 않는다. 컬럼은
 * 있지만 엔티티에 매핑하지 않는다 — 반복 일정은 별도 작업이다.
 */
@Entity
@Table(name = "schedules")
class ScheduleEntity {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private String title;

    private String description;

    @Column(name = "start_at", nullable = false)
    private OffsetDateTime startAt;

    @Column(name = "end_at")
    private OffsetDateTime endAt;

    @Column(name = "all_day", nullable = false)
    private boolean allDay;

    @Column(nullable = false)
    private String timezone;

    private String location;

    private String color;

    @Column(nullable = false)
    private String source;

    @Column(name = "category_id")
    private UUID categoryId;

    @Column(name = "interpretation_id")
    private UUID interpretationId;

    @Column(name = "source_platform")
    private String sourcePlatform;

    @Column(name = "source_channel_name")
    private String sourceChannelName;

    @Column(name = "source_external_message_id")
    private String sourceExternalMessageId;

    @Column(nullable = false)
    private String status;

    protected ScheduleEntity() {}

    private ScheduleEntity(
            UUID id,
            UUID userId,
            String title,
            String description,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            boolean allDay,
            String timezone,
            String location,
            String color,
            UUID categoryId,
            String source,
            UUID interpretationId,
            String sourcePlatform,
            String sourceChannelName,
            String sourceExternalMessageId,
            String status) {
        this.id = id;
        this.userId = userId;
        this.title = title;
        this.description = description;
        this.startAt = startAt;
        this.endAt = endAt;
        this.allDay = allDay;
        this.timezone = timezone;
        this.location = location;
        this.color = color;
        this.categoryId = categoryId;
        this.source = source;
        this.interpretationId = interpretationId;
        this.sourcePlatform = sourcePlatform;
        this.sourceChannelName = sourceChannelName;
        this.sourceExternalMessageId = sourceExternalMessageId;
        this.status = status;
    }

    static ScheduleEntity from(Schedule schedule) {
        return new ScheduleEntity(
                schedule.id(),
                schedule.userId(),
                schedule.title(),
                schedule.description(),
                schedule.startAt(),
                schedule.endAt(),
                schedule.allDay(),
                schedule.timezone().getId(),
                schedule.location(),
                schedule.color(),
                schedule.categoryId(),
                schedule.source().name(),
                schedule.interpretationId(),
                schedule.origin().platform(),
                schedule.origin().channelName(),
                schedule.origin().externalMessageId(),
                schedule.status().name());
    }

    Schedule toDomain(List<Integer> reminderMinutesBeforeList) {
        return new Schedule(
                id,
                userId,
                title,
                description,
                startAt,
                endAt,
                allDay,
                ZoneId.of(timezone),
                location,
                color,
                categoryId,
                ScheduleSource.valueOf(source),
                interpretationId,
                new ScheduleOrigin(sourcePlatform, sourceChannelName, sourceExternalMessageId),
                ScheduleStatus.valueOf(status),
                reminderMinutesBeforeList);
    }

    UUID id() {
        return id;
    }

    OffsetDateTime startAt() {
        return startAt;
    }
}
