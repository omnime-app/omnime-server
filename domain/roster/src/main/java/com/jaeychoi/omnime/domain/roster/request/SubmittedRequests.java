package com.jaeychoi.omnime.domain.roster.request;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 근무표 하나에 들어온 신청 전부 — 보낸 사람만 있다. 규칙 검사·칸 후보·사전 점검이 읽는다. */
public record SubmittedRequests(Map<UUID, MemberRequest> byMember) {

    public static final SubmittedRequests NONE = new SubmittedRequests(Map.of());

    public SubmittedRequests {
        byMember = Map.copyOf(byMember);
    }

    public static SubmittedRequests of(Collection<MemberRequest> requests) {
        return new SubmittedRequests(
                requests.stream().collect(Collectors.toMap(MemberRequest::memberId, Function.identity())));
    }

    public Optional<MemberRequest> of(UUID memberId) {
        return Optional.ofNullable(byMember.get(memberId));
    }

    public boolean has(UUID memberId, LocalDate date, RequestKind kind) {
        MemberRequest request = byMember.get(memberId);
        return request != null && request.has(date, kind);
    }

    /** 그날 그 표시를 낸 사람 수. 원해요는 근무 시간대까지 같아야 센다. */
    public int countOn(LocalDate date, RequestKind kind, String shiftId, Collection<UUID> among) {
        return (int) among.stream()
                .map(byMember::get)
                .filter(request -> request != null
                        && request.on(date)
                                .filter(day -> day.kind() == kind
                                        && (kind != RequestKind.SHIFT_WISH
                                                || day.shiftId().equals(shiftId)))
                                .isPresent())
                .count();
    }
}
