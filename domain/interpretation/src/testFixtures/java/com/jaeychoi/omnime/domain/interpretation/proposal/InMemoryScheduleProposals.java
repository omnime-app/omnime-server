package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 테스트 전용 인메모리 구현. 실제 어댑터가 SQL로 지켜야 할 계약 — 소유자 일치, 상태별 최신순 — 을
 * 그대로 흉내낸다. 최신순은 id가 UUIDv7이라 id 역순과 같다.
 */
public final class InMemoryScheduleProposals implements ScheduleProposalRepository {

    private final Map<UUID, ScheduleProposal> stored = new LinkedHashMap<>();
    /** 닫은 제안 → 닫은 요청. 도메인 모델에 없는 칸이라 따로 든다. */
    private final Map<UUID, UUID> dismissedBy = new LinkedHashMap<>();
    /**
     * 고쳐서 수락한 제안. 실제 어댑터처럼 저장({@link #save})으로는 바뀌지 않고 {@link #acceptEdited}만 적으며, 대기로 돌아가면 빠진다.
     * 읽는 제안의 {@link ScheduleProposal#acceptedEdited()}가 이 칸을 따른다.
     */
    private final Set<UUID> acceptedEdited = new HashSet<>();

    @Override
    public synchronized ScheduleProposal save(ScheduleProposal proposal) {
        ScheduleProposal kept = flagged(proposal, acceptedEdited.contains(proposal.id()));
        stored.put(proposal.id(), kept);
        return kept;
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
        if (next == ProposalStatus.PENDING) {
            acceptedEdited.remove(id);
        }
        return true;
    }

    @Override
    public synchronized boolean acceptEdited(UUID id, UUID userId) {
        if (!compareAndSetStatus(id, userId, ProposalStatus.PENDING, ProposalStatus.ACCEPTED)) {
            return false;
        }
        acceptedEdited.add(id);
        stored.put(id, flagged(stored.get(id), true));
        return true;
    }

    /** 고쳐서 수락한 것으로 적혀 있는지. 실제 어댑터에서는 {@code interpretations.accepted_edited}다. */
    public synchronized boolean wasAcceptedEdited(UUID id) {
        return acceptedEdited.contains(id);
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

    /** 실제 어댑터처럼 대기일 때만 거절로 옮기고, 같은 자리에서 닫은 요청을 적는다. */
    @Override
    public synchronized boolean markDismissed(UUID id, UUID userId, UUID requestId) {
        if (!compareAndSetStatus(id, userId, ProposalStatus.PENDING, ProposalStatus.REJECTED)) {
            return false;
        }
        dismissedBy.put(id, requestId);
        return true;
    }

    @Override
    public synchronized Map<UUID, List<DismissedProposal>> findDismissedBy(UUID userId, Collection<UUID> requestIds) {
        return dismissedBy.entrySet().stream()
                .filter(entry -> requestIds.contains(entry.getValue()))
                .map(entry -> stored.get(entry.getKey()))
                .filter(proposal -> proposal.userId().equals(userId))
                .sorted(Comparator.comparing(ScheduleProposal::id))
                .collect(Collectors.groupingBy(
                        proposal -> dismissedBy.get(proposal.id()),
                        LinkedHashMap::new,
                        Collectors.mapping(
                                proposal -> new DismissedProposal(
                                        proposal.id(),
                                        proposal.proposedSchedule().title()),
                                Collectors.toList())));
    }

    /** 이 제안을 닫은 요청. 닫히지 않았으면 비어 있다. */
    public Optional<UUID> dismissedBy(UUID id) {
        return Optional.ofNullable(dismissedBy.get(id));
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
                correctedById,
                proposal.courseEdits(),
                proposal.team(),
                null,
                // 실제 어댑터의 트리거처럼 대기로 돌아가면 지우고, 그 밖에는 그대로 둔다.
                status != ProposalStatus.PENDING && proposal.acceptedEdited());
    }

    /** 고쳐서 받아들임 표시만 바꾼 사본. */
    private static ScheduleProposal flagged(ScheduleProposal proposal, boolean edited) {
        return new ScheduleProposal(
                proposal.id(),
                proposal.userId(),
                proposal.groupId(),
                proposal.type(),
                proposal.targetScheduleIds(),
                proposal.targetCandidateIds(),
                proposal.status(),
                proposal.reviewReason(),
                proposal.confidence(),
                proposal.truncated(),
                proposal.originalMessage(),
                proposal.sourceAssetIds(),
                proposal.proposedSchedule(),
                proposal.proposedSteps(),
                proposal.trace(),
                proposal.stepEdits(),
                proposal.stepRoom(),
                proposal.stepsMovedToNote(),
                proposal.stepsBefore(),
                proposal.targetSearch(),
                proposal.undo(),
                proposal.correctedById(),
                proposal.courseEdits(),
                proposal.team(),
                proposal.inviteAnswer(),
                edited);
    }

    @Override
    public Optional<ScheduleProposal> findByIdAndUserId(UUID id, UUID userId) {
        return Optional.ofNullable(stored.get(id))
                .filter(proposal ->
                        proposal.userId().equals(userId) && !proposal.team().shared());
    }

    /** 실제 어댑터처럼 묶음으로 넓힌다. 묶음이 없는 제안은 자기 자신만 돌아온다. */
    @Override
    public List<ScheduleProposal> findGroupMembers(UUID userId, Collection<UUID> ids) {
        List<ScheduleProposal> seeds = ids.stream()
                .map(stored::get)
                .filter(proposal -> proposal != null
                        && proposal.userId().equals(userId)
                        && !proposal.team().shared())
                .toList();
        List<UUID> groupIds = seeds.stream()
                .map(ScheduleProposal::groupId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        Map<UUID, ScheduleProposal> unique = new LinkedHashMap<>();
        seeds.forEach(proposal -> unique.put(proposal.id(), proposal));
        stored.values().stream()
                .filter(proposal -> proposal.userId().equals(userId)
                        && !proposal.team().shared()
                        && groupIds.contains(proposal.groupId()))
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
                .filter(proposal ->
                        proposal.userId().equals(userId) && !proposal.team().shared() && proposal.status() == status)
                .sorted(Comparator.comparing(ScheduleProposal::id).reversed())
                .toList();
    }

    // ---- 모임 제안 — 실제 어댑터처럼 개인 조회와 갈라 본다 ----

    @Override
    public List<ScheduleProposal> findPendingByTeamIds(Collection<UUID> teamIds) {
        return stored.values().stream()
                .filter(proposal -> proposal.team().shared()
                        && teamIds.contains(proposal.team().teamId())
                        && proposal.status() == ProposalStatus.PENDING)
                .sorted(Comparator.comparing(ScheduleProposal::id).reversed())
                .toList();
    }

    @Override
    public List<ScheduleProposal> findTeamGroupMembers(UUID teamId, UUID proposalId) {
        ScheduleProposal seed = stored.get(proposalId);
        if (seed == null || !seed.team().shared() || !seed.team().teamId().equals(teamId)) {
            return List.of();
        }
        if (seed.groupId() == null) {
            return List.of(seed);
        }
        return stored.values().stream()
                .filter(proposal -> proposal.team().shared()
                        && proposal.team().teamId().equals(teamId)
                        && seed.groupId().equals(proposal.groupId()))
                .toList();
    }

    @Override
    public synchronized Optional<ScheduleProposal> lockTeamProposal(UUID id, UUID teamId) {
        return Optional.ofNullable(stored.get(id))
                .filter(proposal ->
                        proposal.team().shared() && proposal.team().teamId().equals(teamId));
    }

    @Override
    public synchronized boolean resolveTeamProposal(UUID id, UUID teamId, ProposalStatus next, UUID resolvedBy) {
        ScheduleProposal proposal = stored.get(id);
        if (proposal == null
                || !proposal.team().shared()
                || !proposal.team().teamId().equals(teamId)
                || proposal.status() != ProposalStatus.PENDING) {
            return false;
        }
        stored.put(
                id,
                withStatus(proposal, next, proposal.correctedById())
                        .forTeam(proposal.team().resolvedBy(resolvedBy)));
        return true;
    }

    @Override
    public synchronized Optional<ScheduleProposal> lockAskedTeamProposal(UUID id, UUID teamId, UUID userId) {
        return Optional.ofNullable(stored.get(id)).filter(proposal -> asked(proposal, teamId, userId));
    }

    @Override
    public synchronized boolean resolveAskedTeamProposal(UUID id, UUID teamId, UUID userId, ProposalStatus next) {
        ScheduleProposal proposal = stored.get(id);
        if (proposal == null || !asked(proposal, teamId, userId) || proposal.status() != ProposalStatus.PENDING) {
            return false;
        }
        stored.put(
                id,
                withStatus(proposal, next, proposal.correctedById())
                        .forTeam(proposal.team().resolvedBy(userId)));
        return true;
    }

    private static boolean asked(ScheduleProposal proposal, UUID teamId, UUID userId) {
        return proposal.team().asked()
                && proposal.team().teamId().equals(teamId)
                && proposal.userId().equals(userId);
    }
}
