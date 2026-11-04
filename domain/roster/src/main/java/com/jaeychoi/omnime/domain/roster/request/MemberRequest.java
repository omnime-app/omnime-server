package com.jaeychoi.omnime.domain.roster.request;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 한 사람의 신청 — 보낼 때마다 통째로 바뀐다(화면 3절 "마감 전까지 다시 열어 고칠 수 있다").
 *
 * @param days 날짜 차례, 한 날에 하나
 * @param desiredShiftCount 이 기간 원하는 근무 수(되도록). 비면 규칙 안에서 고르게
 * @param note 하고 싶은 말. 저장할 때 잠근다
 * @param submittedAt 마지막으로 보낸 때. 보낸 적이 없으면 비어 있다
 */
public record MemberRequest(
        UUID memberId, List<RequestDay> days, Integer desiredShiftCount, String note, Instant submittedAt) {

    public MemberRequest {
        days = List.copyOf(days == null ? List.of() : days);
    }

    /** 아직 보내지 않은 사람 — 모든 날이 괜찮다. */
    public static MemberRequest empty(UUID memberId) {
        return new MemberRequest(memberId, List.of(), null, null, null);
    }

    public boolean submitted() {
        return submittedAt != null;
    }

    public Optional<RequestDay> on(LocalDate date) {
        return days.stream().filter(day -> day.date().equals(date)).findFirst();
    }

    public boolean has(LocalDate date, RequestKind kind) {
        return on(date).filter(day -> day.kind() == kind).isPresent();
    }

    public int count(RequestKind kind) {
        return (int) days.stream().filter(day -> day.kind() == kind).count();
    }
}
