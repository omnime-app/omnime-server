package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import com.jaeychoi.omnime.domain.interpretation.proposal.DismissedProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;
import com.jaeychoi.omnime.infrastructure.persistence.crypto.SealedText;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaScheduleProposalRepository implements ScheduleProposalRepository {

    private final ScheduleProposalJpaRepository proposals;
    private final InterpretationAssetJpaRepository sourceAssets;
    private final InterpretationTargetCandidateJpaRepository targetCandidates;
    private final InterpretationTargetJpaRepository targets;

    /**
     * 이미 지워 버린 일정을 가리키는 저장인지.
     *
     * <p>{@code interpretation_targets.schedule_id}는 <b>살아 있는 일정을 가리키는 링크</b>다 —
     * 외래 키가 {@code ON DELETE CASCADE}라 일정이 사라지면 링크도 함께 사라진다. 그런데 취소를
     * 수락하면 일정을 먼저 지우고 그다음 제안을 저장하므로, 링크를 다시 넣으려는 순간 방금 지운
     * id를 되살리려 드는 셈이 되어 제약이 막는다.
     *
     * <pre>insert or update on table "interpretation_targets" violates foreign key constraint</pre>
     *
     * <p>취소 수락이 통째로 500으로 끝났다. 무엇을 지웠는지는 응답이 바로 돌려주고, 지워진 일정을
     * 가리키는 링크는 애초에 있을 자리가 없다.
     *
     * <p><b>확인을 기다리는 취소는 해당하지 않는다.</b> 그때 대상은 아직 달력에 있고, 사용자가 무엇을
     * 지울지 보려면 그 링크가 필요하다.
     */
    private static boolean isFinishedCancel(ScheduleProposal proposal) {
        return proposal.type() == ProposalType.CANCEL && proposal.status() != ProposalStatus.PENDING;
    }

    /**
     * 링크는 제안이 만들어질 때 한 번 정해지고 그 뒤로 바뀌지 않는다(수락·거절은 상태만 뒤집는다).
     * 그래서 지우고 다시 넣지 않고 없을 때만 넣는다 — {@code save}가 merge라 같은 행을 다시 써도
     * 결과가 같고, 상태를 뒤집는 저장이 링크를 지웠다 넣는 왕복을 만들지 않는다.
     */
    @Override
    public ScheduleProposal save(ScheduleProposal proposal) {
        ScheduleProposalEntity saved = proposals.saveAndFlush(ScheduleProposalEntity.from(proposal));
        List<UUID> assetIds = proposal.sourceAssetIds();
        if (!assetIds.isEmpty()) {
            sourceAssets.saveAll(linkEntities(proposal.id(), assetIds));
        }
        // 대상은 **통째로 갈린다.** 사용자가 고른 목록이 곧 대상이라 어느 줄이 사라졌는지 따지는 것보다
        // 지우고 새로 넣는 편이 짧고, 순서(position)도 저절로 맞는다. 대상이 없는 저장은 지울 것도
        // 없으므로 왕복을 만들지 않는다.
        List<UUID> targetIds = proposal.targetScheduleIds();
        if (!targetIds.isEmpty() && !isFinishedCancel(proposal)) {
            targets.deleteByInterpretationId(proposal.id());
            targets.saveAll(targetLinks(proposal.id(), targetIds));
        } else if (!targetIds.isEmpty()) {
            // 끝난 취소는 다시 넣지 못하지만, 사용자가 바꿔 고른 탓에 대상이 아니게 된 링크는 치운다.
            targets.deleteByInterpretationIdAndScheduleIdNotIn(proposal.id(), targetIds);
        }
        // 후보는 자산과 달리 <b>사라질 수 있다</b> — 사용자가 대상을 고르는 순간 남은 후보는 뜻이 없다.
        // 고르지 않은 제안까지 매번 삭제를 내지 않도록, 대상이 정해진 저장에서만 지운다. 비슷한 일정도 같은
        // 링크 행에 깃발로 산다.
        List<UUID> candidateIds = proposal.targetCandidateIds();
        List<UUID> weakIds = proposal.targetSearch().weakCandidateIds();
        if (!candidateIds.isEmpty() || !weakIds.isEmpty()) {
            targetCandidates.saveAll(candidateLinks(proposal.id(), candidateIds, weakIds));
        } else if (!targetIds.isEmpty()) {
            targetCandidates.deleteByInterpretationId(proposal.id());
        }
        return saved.toDomain(assetIds, targetIds, candidateIds, weakIds);
    }

    /**
     * 다시 찾은 제안. 대상·후보 링크를 <b>먼저 비우고</b> 저장한다 — {@link #save}는 없는 링크만 더하므로,
     * 어제의 후보가 오늘은 후보가 아니면 그대로 남는다.
     */
    @Override
    public ScheduleProposal saveRetargeted(ScheduleProposal proposal) {
        targets.deleteByInterpretationId(proposal.id());
        targetCandidates.deleteByInterpretationId(proposal.id());
        return save(proposal);
    }

    /**
     * 상태 한 칸만 조건부로 옮긴다. 행 전체를 저장하지 않는 이유는 링크가 제안이 만들어질 때 정해지고
     * 그 뒤로 바뀌지 않기 때문이고, 무엇보다 <b>이 문장 하나가 곧 판정</b>이라 앞뒤에 다른 쓰기가
     * 끼면 이겼다는 사실이 흐려진다.
     */
    @Override
    public boolean compareAndSetStatus(UUID id, UUID userId, ProposalStatus expected, ProposalStatus next) {
        return proposals.compareAndSetStatus(id, userId, expected.name(), next.name()) == 1;
    }

    @Override
    public boolean acceptEdited(UUID id, UUID userId) {
        return proposals.acceptEdited(id, userId) == 1;
    }

    @Override
    public boolean markCorrected(UUID id, UUID userId, UUID correctedById) {
        return proposals.markCorrected(id, userId, correctedById) == 1;
    }

    @Override
    public boolean markDismissed(UUID id, UUID userId, UUID requestId) {
        return proposals.markDismissed(id, userId, requestId) == 1;
    }

    @Override
    public Map<UUID, List<DismissedProposal>> findDismissedBy(UUID userId, Collection<UUID> requestIds) {
        if (requestIds.isEmpty()) {
            return Map.of();
        }
        return proposals.findDismissedBy(userId, requestIds).stream()
                .collect(Collectors.groupingBy(
                        row -> (UUID) row[0],
                        LinkedHashMap::new,
                        Collectors.mapping(
                                row -> new DismissedProposal((UUID) row[1], SealedText.textOf((SealedText) row[2])),
                                Collectors.toList())));
    }

    @Override
    public void assignGroup(UUID id, UUID userId, UUID groupId) {
        proposals.assignGroupIfAbsent(id, userId, groupId);
    }

    @Override
    public Optional<ScheduleProposal> findByIdAndUserId(UUID id, UUID userId) {
        return proposals.findByIdAndUserIdAndTeamIdIsNull(id, userId).map(entity -> {
            List<InterpretationTargetCandidateEntity> links =
                    targetCandidates.findByInterpretationIdOrderByPosition(id);
            return entity.toDomain(
                    assetIdsOf(id), targetIdsOf(id), scheduleIdsOf(links, false), scheduleIdsOf(links, true));
        });
    }

    @Override
    public List<ScheduleProposal> findByUserIdAndStatus(UUID userId, ProposalStatus status) {
        List<ScheduleProposalEntity> found = proposals.findByUserIdAndStatusOrderByCreatedAtDesc(userId, status.name());
        List<UUID> ids = found.stream().map(ScheduleProposalEntity::id).toList();
        Map<UUID, List<UUID>> assetIds = assetIdsOf(ids);
        Map<UUID, List<UUID>> targetIds = targetIdsOf(ids);
        Map<UUID, List<InterpretationTargetCandidateEntity>> candidates = candidateLinksOf(ids);
        return found.stream()
                .map(entity -> toDomain(entity, assetIds, targetIds, candidates))
                .toList();
    }

    /**
     * 주어진 제안을 먼저 읽고, 묶음이 있는 것만 묶음으로 넓혀 한 번 더 읽는다. 질의 둘로 끝나므로
     * 요청이 백 건이어도 왕복은 늘지 않는다.
     *
     * <p>넓힌 결과에는 처음 준 제안도 들어 있다. 같은 제안이 두 질의에 모두 걸릴 수 있어 id로
     * 합치고, 순서는 먼저 읽은 쪽을 따른다.
     */
    @Override
    public List<ScheduleProposal> findGroupMembers(UUID userId, Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        List<ScheduleProposalEntity> seeds = proposals.findByUserIdAndTeamIdIsNullAndIdIn(userId, ids);
        List<UUID> groupIds = seeds.stream()
                .map(ScheduleProposalEntity::groupId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        Map<UUID, ScheduleProposalEntity> unique = new LinkedHashMap<>();
        seeds.forEach(entity -> unique.put(entity.id(), entity));
        if (!groupIds.isEmpty()) {
            proposals
                    .findByUserIdAndTeamIdIsNullAndGroupIdIn(userId, groupIds)
                    .forEach(entity -> unique.put(entity.id(), entity));
        }
        List<UUID> memberIds = List.copyOf(unique.keySet());
        Map<UUID, List<UUID>> assetIds = assetIdsOf(memberIds);
        Map<UUID, List<UUID>> targetIds = targetIdsOf(memberIds);
        Map<UUID, List<InterpretationTargetCandidateEntity>> candidates = candidateLinksOf(memberIds);
        return unique.values().stream()
                .map(entity -> toDomain(entity, assetIds, targetIds, candidates))
                .toList();
    }

    /**
     * 묶음 id를 먼저 읽고 개수만 세어 온다. 제안 본문도 근거 자산도 읽지 않는다.
     *
     * <p>묶음이 없는 제안은 혼자이므로 1이다 — 세러 갈 것도 없다.
     */
    @Override
    public Map<UUID, Long> countGroupMembers(UUID userId, Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        List<ScheduleProposalEntity> seeds = proposals.findByUserIdAndTeamIdIsNullAndIdIn(userId, ids);
        List<UUID> groupIds = seeds.stream()
                .map(ScheduleProposalEntity::groupId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        Map<UUID, Long> sizeByGroup = groupIds.isEmpty()
                ? Map.of()
                : proposals.countByGroupId(userId, groupIds).stream()
                        .collect(Collectors.toMap(row -> (UUID) row[0], row -> (Long) row[1]));
        return seeds.stream()
                .collect(Collectors.toMap(
                        ScheduleProposalEntity::id,
                        entity -> entity.groupId() == null ? 1L : sizeByGroup.getOrDefault(entity.groupId(), 1L)));
    }

    @Override
    public List<ScheduleProposal> findPendingByTeamIds(Collection<UUID> teamIds) {
        if (teamIds.isEmpty()) {
            return List.of();
        }
        return withLinks(proposals.findPendingByTeamIds(teamIds));
    }

    @Override
    public List<ScheduleProposal> findTeamGroupMembers(UUID teamId, UUID proposalId) {
        return proposals
                .findByIdAndTeamId(proposalId, teamId)
                .map(seed -> seed.groupId() == null
                        ? List.of(seed)
                        : proposals.findByTeamIdAndGroupId(teamId, seed.groupId()))
                .map(this::withLinks)
                .orElse(List.of());
    }

    @Override
    public Optional<ScheduleProposal> lockTeamProposal(UUID id, UUID teamId) {
        return proposals.lockByIdAndTeamId(id, teamId).map(entity -> withLinks(List.of(entity))
                .getFirst());
    }

    @Override
    public boolean resolveTeamProposal(UUID id, UUID teamId, ProposalStatus next, UUID resolvedBy) {
        return proposals.resolveTeamProposal(id, teamId, next.name(), resolvedBy) == 1;
    }

    @Override
    public Optional<ScheduleProposal> lockAskedTeamProposal(UUID id, UUID teamId, UUID userId) {
        return proposals.lockByIdAndAskedTeamId(id, teamId, userId).map(entity -> withLinks(List.of(entity))
                .getFirst());
    }

    @Override
    public boolean resolveAskedTeamProposal(UUID id, UUID teamId, UUID userId, ProposalStatus next) {
        return proposals.resolveAskedTeamProposal(id, teamId, userId, next.name()) == 1;
    }

    private List<ScheduleProposal> withLinks(List<ScheduleProposalEntity> found) {
        List<UUID> ids = found.stream().map(ScheduleProposalEntity::id).toList();
        Map<UUID, List<UUID>> assetIds = assetIdsOf(ids);
        Map<UUID, List<UUID>> targetIds = targetIdsOf(ids);
        Map<UUID, List<InterpretationTargetCandidateEntity>> candidates = candidateLinksOf(ids);
        return found.stream()
                .map(entity -> toDomain(entity, assetIds, targetIds, candidates))
                .toList();
    }

    private List<UUID> assetIdsOf(UUID interpretationId) {
        return sourceAssets.findByInterpretationIdOrderByPosition(interpretationId).stream()
                .map(InterpretationAssetEntity::assetId)
                .toList();
    }

    /** 목록은 링크를 한 번에 읽고 메모리에서 나눈다. 제안마다 질의를 내면 인박스 한 번이 N+1이다. */
    private Map<UUID, List<UUID>> assetIdsOf(List<UUID> interpretationIds) {
        if (interpretationIds.isEmpty()) {
            return Map.of();
        }
        return sourceAssets.findByInterpretationIdInOrderByPosition(interpretationIds).stream()
                .collect(Collectors.groupingBy(
                        InterpretationAssetEntity::interpretationId,
                        Collectors.mapping(InterpretationAssetEntity::assetId, Collectors.toList())));
    }

    private List<UUID> targetIdsOf(UUID interpretationId) {
        return targets.findByInterpretationIdOrderByPosition(interpretationId).stream()
                .map(InterpretationTargetEntity::scheduleId)
                .toList();
    }

    private Map<UUID, List<UUID>> targetIdsOf(List<UUID> interpretationIds) {
        if (interpretationIds.isEmpty()) {
            return Map.of();
        }
        return targets.findByInterpretationIdInOrderByPosition(interpretationIds).stream()
                .collect(Collectors.groupingBy(
                        InterpretationTargetEntity::interpretationId,
                        Collectors.mapping(InterpretationTargetEntity::scheduleId, Collectors.toList())));
    }

    private static ScheduleProposal toDomain(
            ScheduleProposalEntity entity,
            Map<UUID, List<UUID>> assetIds,
            Map<UUID, List<UUID>> targetIds,
            Map<UUID, List<InterpretationTargetCandidateEntity>> candidates) {
        List<InterpretationTargetCandidateEntity> links = candidates.getOrDefault(entity.id(), List.of());
        return entity.toDomain(
                assetIds.getOrDefault(entity.id(), List.of()),
                targetIds.getOrDefault(entity.id(), List.of()),
                scheduleIdsOf(links, false),
                scheduleIdsOf(links, true));
    }

    /** 고를 후보({@code weak = false})와 비슷한 일정({@code weak = true})을 갈라 순서대로. */
    private static List<UUID> scheduleIdsOf(List<InterpretationTargetCandidateEntity> links, boolean weak) {
        return links.stream()
                .filter(link -> link.weak() == weak)
                .map(InterpretationTargetCandidateEntity::scheduleId)
                .toList();
    }

    private Map<UUID, List<InterpretationTargetCandidateEntity>> candidateLinksOf(List<UUID> interpretationIds) {
        if (interpretationIds.isEmpty()) {
            return Map.of();
        }
        return targetCandidates.findByInterpretationIdInOrderByPosition(interpretationIds).stream()
                .collect(Collectors.groupingBy(InterpretationTargetCandidateEntity::interpretationId));
    }

    /** 후보가 먼저, 비슷한 일정이 뒤에 온다. 한 제안에 둘이 함께 차는 일은 없지만 순서는 겹치지 않게 이어 붙인다. */
    private static List<InterpretationTargetCandidateEntity> candidateLinks(
            UUID interpretationId, List<UUID> candidateIds, List<UUID> weakIds) {
        List<InterpretationTargetCandidateEntity> links = new java.util.ArrayList<>();
        for (UUID scheduleId : candidateIds) {
            links.add(
                    new InterpretationTargetCandidateEntity(interpretationId, scheduleId, (short) links.size(), false));
        }
        for (UUID scheduleId : weakIds) {
            if (!candidateIds.contains(scheduleId)) {
                links.add(new InterpretationTargetCandidateEntity(
                        interpretationId, scheduleId, (short) links.size(), true));
            }
        }
        return links;
    }

    private static List<InterpretationTargetEntity> targetLinks(UUID interpretationId, List<UUID> scheduleIds) {
        return IntStream.range(0, scheduleIds.size())
                .mapToObj(position ->
                        new InterpretationTargetEntity(interpretationId, scheduleIds.get(position), (short) position))
                .toList();
    }

    private static List<InterpretationAssetEntity> linkEntities(UUID interpretationId, List<UUID> assetIds) {
        return IntStream.range(0, assetIds.size())
                .mapToObj(position ->
                        new InterpretationAssetEntity(interpretationId, assetIds.get(position), (short) position))
                .toList();
    }
}
