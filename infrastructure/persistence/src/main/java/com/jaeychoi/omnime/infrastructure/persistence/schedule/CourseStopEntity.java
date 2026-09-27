package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.schedule.course.CourseStop;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedText;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedTextConverter;

/**
 * 여정의 코스 한 줄. 글 세 칸은 잠가 둔다 — {@link ScheduleStepEntity}와 같다. 질의는 일정 id와 날로만 건다.
 */
@Entity
@Table(name = "schedule_course_stops")
class CourseStopEntity {

    @Id
    private UUID id;

    @Column(name = "schedule_id", nullable = false)
    private UUID scheduleId;

    @Column(name = "day", nullable = false)
    private LocalDate day;

    @Column(name = "at_time")
    private LocalTime atTime;

    @Convert(converter = SealedTextConverter.class)
    @Column(name = "title_enc", nullable = false)
    private SealedText titleEnc;

    @Convert(converter = SealedTextConverter.class)
    @Column(name = "location_enc")
    private SealedText locationEnc;

    @Convert(converter = SealedTextConverter.class)
    @Column(name = "memo_enc")
    private SealedText memoEnc;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    protected CourseStopEntity() {}

    static CourseStopEntity from(UUID scheduleId, CourseStop stop) {
        CourseStopEntity entity = new CourseStopEntity();
        entity.id = stop.id();
        entity.scheduleId = scheduleId;
        entity.createdAt = stop.createdAt();
        entity.apply(stop);
        return entity;
    }

    void apply(CourseStop stop) {
        day = stop.day();
        atTime = stop.time();
        titleEnc = SealedText.of(stop.title());
        locationEnc = stop.location() == null ? null : SealedText.of(stop.location());
        memoEnc = stop.memo() == null ? null : SealedText.of(stop.memo());
    }

    UUID scheduleId() {
        return scheduleId;
    }

    CourseStop toDomain() {
        return new CourseStop(
                id,
                day,
                atTime,
                SealedText.textOf(titleEnc),
                locationEnc == null ? null : SealedText.textOf(locationEnc),
                memoEnc == null ? null : SealedText.textOf(memoEnc),
                createdAt);
    }
}
