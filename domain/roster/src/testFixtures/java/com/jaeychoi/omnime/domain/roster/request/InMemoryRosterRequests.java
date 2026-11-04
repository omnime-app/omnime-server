package com.jaeychoi.omnime.domain.roster.request;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** 신청 저장소의 인메모리 대역. 지움 표시는 남기지 않고 지금 것만 든다. */
public class InMemoryRosterRequests implements RosterRequests {

    private final Map<UUID, Map<UUID, MemberRequest>> requests = new HashMap<>();
    private final Set<String> reminded = new HashSet<>();

    @Override
    public synchronized Optional<MemberRequest> find(UUID rosterId, UUID memberId) {
        return Optional.ofNullable(requests.getOrDefault(rosterId, Map.of()).get(memberId));
    }

    @Override
    public synchronized SubmittedRequests all(UUID rosterId) {
        return SubmittedRequests.of(requests.getOrDefault(rosterId, Map.of()).values());
    }

    @Override
    public synchronized void replace(UUID rosterId, MemberRequest request, Instant now) {
        requests.computeIfAbsent(rosterId, any -> new HashMap<>()).put(request.memberId(), request);
    }

    @Override
    public synchronized void withdrawDay(UUID rosterId, UUID memberId, LocalDate date, RequestKind kind, Instant now) {
        MemberRequest request = requests.getOrDefault(rosterId, Map.of()).get(memberId);
        if (request == null) {
            return;
        }
        List<RequestDay> days = new ArrayList<>(request.days());
        days.removeIf(day -> day.date().equals(date) && day.kind() == kind);
        requests.get(rosterId)
                .put(
                        memberId,
                        new MemberRequest(
                                memberId, days, request.desiredShiftCount(), request.note(), request.submittedAt()));
    }

    @Override
    public synchronized Set<UUID> markReminded(UUID rosterId, LocalDate day, Collection<UUID> userIds, Instant now) {
        Set<UUID> first = new LinkedHashSet<>();
        for (UUID userId : userIds) {
            if (reminded.add(rosterId + "/" + day + "/" + userId)) {
                first.add(userId);
            }
        }
        return first;
    }
}
