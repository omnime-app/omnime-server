package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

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

    /** 실제 어댑터의 조건부 UPDATE와 같은 계약이다 -- 기대한 상태일 때만 옮기고, 옮겼는지를 돌려준다. */
    @Override
    public synchronized boolean compareAndSetStatus(
            UUID id, UUID userId, ProposalStatus expected, ProposalStatus next) {
        ScheduleProposal proposal = stored.get(id);
        if (proposal == null || !proposal.userId().equals(userId) || proposal.status() != expected) {
            return false;
        }
        stored.put(id, withStatus(proposal, next, proposal.correctedById()));
        return true;
    }

    @Override
    public synchronized boolean markCorrected(UUID id, UUID userId, UUID correctedById) {
        ScheduleProposal proposal = stored.get(id);
        if (proposal == null || !proposal.userId().equals(userId) || proposal.status() != ProposalStatus.PENDING) {
            return false;
        }
        stored.put(id, withStatus(proposal, ProposalStatus.CORRECTED, correctedById));
        return true;
    }

    @Override
    public synchronized void assignGroup(UUID id, UUID userId, UUID groupId) {
        ScheduleProposal proposal = stored.get(id);
        if (proposal == null || !proposal.userId().equals(userId) || proposal.groupId() != null) {
            return;
        }
        stored.put(id, proposal.inGroup(groupId));
    }

    private static ScheduleProposal withStatus(ScheduleProposal proposal, ProposalStatus status, UUID correctedById) {
        return new ScheduleProposal(
                proposal.id(),
                proposal.userId(),
                proposal.groupId(),
                proposal.type(),
                proposal.targetScheduleIds(),
                proposal.targetCandidateIds(),
                status,
                proposal.reviewReason(),
                proposal.confidence(),
                proposal.truncated(),
                proposal.originalMessage(),
                proposal.sourceAssetIds(),
                proposal.proposedSchedule(),
                // 실제 어댑터는 저장된 칸에서 그대로 읽어 온다. 여기서 비우면 대역이 진짜보다
                // 너그러워져, 상태를 바꾸면 하위 작업이 사라지는 것을 시험이 못 본다.
                proposal.proposedSteps(),
                proposal.trace(),
                // 실제 어댑터는 상태 한 칸만 옮기고 나머지는 그대로 둔다. 되돌리기 재료가 여기서 사라지면 되돌리기를
                // 다시 시도하는 흐름을 시험이 못 본다.
                proposal.stepEdits(),
                proposal.stepRoom(),
                proposal.stepsMovedToNote(),
                proposal.stepsBefore(),
                proposal.targetSearch(),
                proposal.undo(),
                correctedById);
    }

    @Override
    public Optional<ScheduleProposal> findByIdAndUserId(UUID id, UUID userId) {
        return Optional.ofNullable(stored.get(id))
                .filter(proposal -> proposal.userId().equals(userId));
    }

    /** 실제 어댑터처럼 묶음으로 넓힌다. 묶음이 없는 제안은 자기 자신만 돌아온다. */
    @Override
    public List<ScheduleProposal> findGroupMembers(UUID userId, Collection<UUID> ids) {
        List<ScheduleProposal> seeds = ids.stream()
                .map(stored::get)
                .filter(proposal -> proposal != null && proposal.userId().equals(userId))
                .toList();
        List<UUID> groupIds = seeds.stream()
                .map(ScheduleProposal::groupId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        Map<UUID, ScheduleProposal> unique = new LinkedHashMap<>();
        seeds.forEach(proposal -> unique.put(proposal.id(), proposal));
        stored.values().stream()
                .filter(proposal -> proposal.userId().equals(userId) && groupIds.contains(proposal.groupId()))
                .forEach(proposal -> unique.put(proposal.id(), proposal));
        return List.copyOf(unique.values());
    }

    @Override
    public Map<UUID, Long> countGroupMembers(UUID userId, Collection<UUID> ids) {
        return findGroupMembers(userId, ids).stream()
                .filter(proposal -> ids.contains(proposal.id()))
                .collect(Collectors.toMap(
                        ScheduleProposal::id,
                        proposal -> proposal.groupId() == null
                                ? 1L
                                : stored.values().stream()
                                        .filter(other -> other.userId().equals(userId)
                                                && proposal.groupId().equals(other.groupId()))
                                        .count()));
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
