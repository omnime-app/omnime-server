package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 테스트 전용 인메모리 구현. 실제 어댑터가 SQL로 지켜야 할 계약 — 소유자 일치, 상태별 최신순 — 을
 * 그대로 흉내낸다. 최신순은 id가 UUIDv7이라 id 역순과 같다.
 */
public final class InMemoryScheduleProposals implements ScheduleProposalRepository {

    private final Map<UUID, ScheduleProposal> stored = new LinkedHashMap<>();

    @Override
    public ScheduleProposal save(ScheduleProposal proposal) {
        stored.put(proposal.id(), proposal);
        return proposal;
    }

    @Override
    public Optional<ScheduleProposal> findByIdAndUserId(UUID id, UUID userId) {
        return Optional.ofNullable(stored.get(id))
                .filter(proposal -> proposal.userId().equals(userId));
    }

    @Override
    public List<ScheduleProposal> findByUserIdAndStatus(UUID userId, ProposalStatus status) {
        List<ScheduleProposal> found = new ArrayList<>(stored.values());
        return found.stream()
                .filter(proposal -> proposal.userId().equals(userId) && proposal.status() == status)
                .sorted(Comparator.comparing(ScheduleProposal::id).reversed())
                .toList();
    }
}
