package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.OffsetDateTime;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.TargetSnapshot;

/**
 * 변경·취소가 가리킬 수 있는 확정 일정 하나. {@code domain:schedule}의 타입을 그대로 쓰지 않는 이유는
 * 이 모듈이 그 모듈을 알지 못하기 때문이고, 쓰는 것도 이만큼뿐이다 — <b>애그리거트를 통째로 읽지 않는다.</b>
 *
 * <p>{@code origin}은 이 일정이 어느 출처의 어느 방에서 만들어졌는지다. 손으로 만든 일정에는 없다. 같은 방의 재공지를
 * 알아보는 데 쓴다({@link DetectDuplicateSchedule}).
 *
 * <p>{@code recurring}은 반복 계열인지다. 계열을 바꾸면 모든 회차가 함께 바뀌므로 그런 제안은 자동으로 반영하지 않는다.
 *
 * <p>{@code endAt}·{@code allDay}는 정할 때의 시각을 제안에 남기는 데 쓴다. {@code completed}는 해낸 할 일인지다(완료
 * 기록이 있는, 회차가 하나뿐인 할 일).
 *
 * <p>{@code occurrence}는 반복 계열에서 <b>이 요청이 가리킨 회차</b>다 — 말한 기간 안의 첫 회차, 없으면 지금 이후 다음
 * 회차(회차 예외 반영, 사용자 시간대). 제안에 고정해 두고 "이번 회차만" 반영이 그 날짜를 쓴다. 반복이 아니거나 모르면
 * 비어 있다.
 *
 * <p>{@code shared}는 <b>편집자로 함께하는 남의 일정</b>이라는 표시다. 고칠 수는 있지만 지우기는 소유자만 하므로, 취소는
 * 이 일정을 대상으로 받지 않는다.
 */
public record ScheduleTargetCandidate(
        UUID scheduleId,
        String title,
        String description,
        OffsetDateTime startAt,
        OffsetDateTime endAt,
        boolean allDay,
        InterpretationOrigin origin,
        boolean recurring,
        boolean completed,
        PointedOccurrence occurrence,
        boolean shared) {

    /** 회차를 모르는 후보. 반복이 아니거나 이 칸을 채우지 않는 대역이다. */
    public ScheduleTargetCandidate(
            UUID scheduleId,
            String title,
            String description,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            boolean allDay,
            InterpretationOrigin origin,
            boolean recurring,
            boolean completed) {
        this(scheduleId, title, description, startAt, endAt, allDay, origin, recurring, completed, null, false);
    }

    /**
     * 반복 계열에서 가리킨 회차.
     *
     * @param date 원래 날짜(사용자 시간대) — 회차 예외의 키
     * @param startAt 그 회차의 시작(회차 예외 반영)
     * @param endAt 그 회차의 끝
     * @param allDay 그 회차가 종일인가
     */
    public record PointedOccurrence(
            java.time.LocalDate date, OffsetDateTime startAt, OffsetDateTime endAt, boolean allDay) {}

    /** 회차를 아는, 내 일정인 후보. */
    public ScheduleTargetCandidate(
            UUID scheduleId,
            String title,
            String description,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            boolean allDay,
            InterpretationOrigin origin,
            boolean recurring,
            boolean completed,
            PointedOccurrence occurrence) {
        this(scheduleId, title, description, startAt, endAt, allDay, origin, recurring, completed, occurrence, false);
    }

    /** 편집자로 함께하는 일정이라는 표시를 단 같은 후보. */
    public ScheduleTargetCandidate asShared() {
        return new ScheduleTargetCandidate(
                scheduleId, title, description, startAt, endAt, allDay, origin, recurring, completed, occurrence, true);
    }

    /** 시각·완료를 모르는 후보(시험의 대역). 끝은 시작과 같고, 종일도 해낸 것도 아니다. */
    public ScheduleTargetCandidate(
            UUID scheduleId,
            String title,
            String description,
            OffsetDateTime startAt,
            InterpretationOrigin origin,
            boolean recurring) {
        this(scheduleId, title, description, startAt, startAt, false, origin, recurring, false);
    }

    /** 정할 때의 시각(반복 계열이면 가리킨 회차까지). 수락할 때 그 사이 바뀌었는지 견주는 기준이고, 회차를 고정한다. */
    public TargetSnapshot snapshot() {
        if (occurrence == null) {
            return new TargetSnapshot(startAt, endAt, allDay);
        }
        return new TargetSnapshot(
                startAt,
                endAt,
                allDay,
                occurrence.date(),
                occurrence.startAt(),
                occurrence.endAt(),
                occurrence.allDay());
    }

    /** 임베딩으로 잴 텍스트. 설명이 없으면 제목뿐이다. */
    String matchableText() {
        return matchableText(title, description);
    }

    /**
     * 임베딩으로 잴 텍스트를 짓는 규칙. 일정마다 저장해 두는 의미 벡터({@link ScheduleMeaningVector})도 이 규칙으로
     * 뜬다 — 규칙이 둘이면 저장한 벡터와 점수 매길 때의 벡터가 다른 글을 재게 된다.
     */
    public static String matchableText(String title, String description) {
        if (description == null || description.isBlank()) {
            return title == null ? "" : title;
        }
        return (title == null ? "" : title + " ") + description.strip();
    }
}
