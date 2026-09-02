package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSource;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleStatus;

/**
 * {@code recurrence_rule}에는 {@link ScheduleRecurrence} 이름을 그대로 담는다. 회차로 펼치는 일은
 * 클라이언트가 하므로 계열은 언제나 한 행이다. V9 이전 행은 값이 없어 {@code NONE}으로 읽는다.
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

    /** 제공자 안에서 변하지 않는 방 식별자. 판정은 이름이 아니라 이 값으로 맞댄다. */
    @Column(name = "source_room_id")
    private String sourceRoomId;

    /** 사용자에게 보여 주는 방 이름. 바뀌고 겹치므로 화면 밖에서는 쓰지 않는다. */
    @Column(name = "source_channel_name")
    private String sourceChannelName;

    @Column(name = "source_external_message_id")
    private String sourceExternalMessageId;

    @Column(nullable = false)
    private String status;

    @Column(name = "recurrence_rule")
    private String recurrenceRule;

    @Column(name = "recurrence_end_at")
    private OffsetDateTime recurrenceEndAt;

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
            String sourceRoomId,
            String sourceChannelName,
            String sourceExternalMessageId,
            String status,
            String recurrenceRule,
            OffsetDateTime recurrenceEndAt) {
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
        this.sourceRoomId = sourceRoomId;
        this.sourceChannelName = sourceChannelName;
        this.sourceExternalMessageId = sourceExternalMessageId;
        this.status = status;
        this.recurrenceRule = recurrenceRule;
        this.recurrenceEndAt = recurrenceEndAt;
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
                schedule.origin().roomId(),
                schedule.origin().channelName(),
                schedule.origin().externalMessageId(),
                schedule.status().name(),
                schedule.recurrence().name(),
                schedule.recurrenceEndAt());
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
                new ScheduleOrigin(sourcePlatform, sourceRoomId, sourceChannelName, sourceExternalMessageId),
                ScheduleStatus.valueOf(status),
                reminderMinutesBeforeList,
                recurrenceRule == null ? ScheduleRecurrence.NONE : ScheduleRecurrence.valueOf(recurrenceRule),
                recurrenceEndAt);
    }

    UUID id() {
        return id;
    }

    OffsetDateTime startAt() {
        return startAt;
    }
}
