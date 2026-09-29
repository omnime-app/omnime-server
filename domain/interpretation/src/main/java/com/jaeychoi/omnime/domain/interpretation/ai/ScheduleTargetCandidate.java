package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.OffsetDateTime;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.TargetSnapshot;

/**
 * 변경·취소가 가리킬 수 있는 확정 일정 하나. {@code domain:schedule}의 타입을 그대로 쓰지 않는 이유는
 * 이 모듈이 그 모듈을 알지 못하기 때문이고, 판정에 필요한 것도 이만큼뿐이다 — <b>애그리거트를 통째로
 * 읽지 않는다.</b> 후보는 매 해석마다 수십 건이라 그 차이가 그대로 비용이다.
 *
 * <p>{@code description}을 함께 싣는 이유는 <b>제목만으로는 못 찾는 일정이 있기 때문이다.</b>
 * "발표 준비 자료"라는 말이 가리키는 일정의 제목이 "팀 프로젝트"이고 설명이 "최종 발표 자료 준비"인
 * 경우가 실제로 있다. 임베딩에 둘을 이어 붙여 재고, 이 값은 이 조회 말고는 얻을 데가 없다.
 *
 * <p>{@code origin}은 이 일정이 어느 출처의 어느 방에서 만들어졌는지다. 손으로 만든 일정에는 없다.
 * 같은 데서 온 메시지가 같은 데서 온 일정을 가리킬 가능성이 높아 점수에 쓴다 —
 * {@link OriginAffinity}가 그 몫을 정한다.
 *
 * <p>{@code recurring}은 <b>거리로 줄 세울 수 없는 후보</b>라는 표시다. 반복 계열의 {@code startAt}은
 * 첫 회차라, 3주 전에 시작한 매주 스터디를 "다음주" 요청에서 거리 21일로 재면 상한에 밀려 잘린다.
 * 계열이 살아 있으면 그 날에도 회차가 있으므로 거리를 매길 근거가 없다.
 *
 * <p>{@code endAt}·{@code allDay}는 이 일정이 <b>이미 끝났는지</b>와, 찾을 때의 시각을 제안에 남기는 데 쓴다.
 * {@code completed}는 해낸 할 일인지다(완료 기록이 있는, 회차가 하나뿐인 할 일). 날짜를 말하지 않은 요청에서
 * 끝난 일정과 해낸 할 일은 점수를 낮춘다 — "회의 취소"가 지난주 회의에 걸리지 않게.
 *
 * <p>{@code occurrence}는 반복 계열에서 <b>이 요청이 가리킨 회차</b>다 — 말한 기간 안의 첫 회차, 없으면 지금 이후 다음
 * 회차(회차 예외 반영, 사용자 시간대). 찾을 때 제안에 고정해 두고 "이번 회차만" 반영이 그 날짜를 쓴다. 반복이 아니거나
 * 모르면 비어 있다.
 *
 * <p>{@code shared}는 <b>편집자로 함께하는 남의 일정</b>이라는 표시다. 고칠 수는 있지만 지우기는 소유자만 하므로, 취소의
 * 대상 찾기는 이 후보를 뺀다.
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

    /**
     * {@code now}보다 앞서 <b>끝난</b> 일정인가. 반복 계열은 끝나지 않는다 — 다음 회차가 있다.
     *
     * <p>시작이 아니라 끝을 보는 이유는 오늘의 종일 일정 때문이다. 0시에 시작해 지금 진행 중인 일정을 "지난
     * 일정"으로 낮추면 "오늘 휴가 취소"가 바로 그 휴가를 놓친다. 끝이 없는 종일 일정은 그날 하루로 본다.
     */
    boolean finishedBefore(OffsetDateTime now) {
        if (recurring || startAt == null || now == null) {
            return false;
        }
        OffsetDateTime end = endAt != null && !endAt.isBefore(startAt) ? endAt : startAt;
        if (allDay && !end.isAfter(startAt)) {
            end = startAt.plusDays(1);
        }
        return end.isBefore(now);
    }

    /** 가리킨 회차를 바꾼 후보. "그거"가 방금 바꾼 회차를 가리킬 때 쓴다. */
    public ScheduleTargetCandidate withOccurrence(PointedOccurrence pointed) {
        return new ScheduleTargetCandidate(
                scheduleId, title, description, startAt, endAt, allDay, origin, recurring, completed, pointed, shared);
    }

    /** 찾을 때의 시각(반복 계열이면 가리킨 회차까지). 수락할 때 그 사이 바뀌었는지 견주는 기준이고, 회차를 고정한다. */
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
