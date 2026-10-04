package com.jaeychoi.omnime.domain.schedule.team;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 모임 일정 응답 한 줄. 요청·신청은 사람마다 한 줄이라 상태만 바뀌고, 다시 묻기는 (일정, 사람, 회차)마다 기다리는 줄이 하나다.
 *
 * @param occurrenceDate 다시 묻기가 반복 일정의 한 회차에 대한 것일 때 그 회차의 원래 날짜. 계열 전체거나 다시 묻기가 아니면 비어 있다
 * @param decidedBy 답한 사람. 정기 작업이 닫았으면 비어 있다
 */
public record TeamScheduleRequest(
        UUID id,
        UUID scheduleId,
        UUID userId,
        TeamRequestKind kind,
        LocalDate occurrenceDate,
        TeamRequestStatus status,
        Instant createdAt,
        Instant decidedAt,
        UUID decidedBy) {

    public TeamScheduleRequest {
        if (kind != TeamRequestKind.RECONFIRM && occurrenceDate != null) {
            throw new IllegalArgumentException("only a reconfirmation names an occurrence");
        }
        if ((status == TeamRequestStatus.PENDING) != (decidedAt == null)) {
            throw new IllegalArgumentException("a request is decided exactly when it is no longer pending");
        }
    }

    /** 새로 기다리는 줄. */
    public static TeamScheduleRequest pending(
            UUID scheduleId, UUID userId, TeamRequestKind kind, LocalDate occurrenceDate, Instant now) {
        return new TeamScheduleRequest(
                UuidV7.generate(now),
                scheduleId,
                userId,
                kind,
                occurrenceDate,
                TeamRequestStatus.PENDING,
                now,
                null,
                null);
    }

    /** 같은 줄을 이 상태로 닫는다. {@code by}는 정기 작업이면 비어 있다. */
    public TeamScheduleRequest decided(TeamRequestStatus next, UUID by, Instant now) {
        return new TeamScheduleRequest(id, scheduleId, userId, kind, occurrenceDate, next, createdAt, now, by);
    }

    /**
     * 같은 줄을 다시 기다리는 상태로 — 취소했던 신청을 다시 낼 때. 요청·신청은 사람마다 한 줄이라 새 줄을 만들지 않는다. 만든 때는
     * 다시 낸 때로 바꾼다(기다리는 신청의 차례가 그것이다).
     */
    public TeamScheduleRequest reopened(Instant now) {
        return new TeamScheduleRequest(
                id, scheduleId, userId, kind, occurrenceDate, TeamRequestStatus.PENDING, now, null, null);
    }

    public boolean is(TeamRequestKind expectedKind, TeamRequestStatus expectedStatus) {
        return kind == expectedKind && status == expectedStatus;
    }

    /** 계열 전체에 대한 다시 묻기인가. */
    public boolean coversSeries() {
        return kind == TeamRequestKind.RECONFIRM && occurrenceDate == null;
    }
}
