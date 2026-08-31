package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaScheduleProposalRepository implements ScheduleProposalRepository {

    private final ScheduleProposalJpaRepository proposals;
    private final InterpretationAssetJpaRepository sourceAssets;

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
        return saved.toDomain(assetIds);
    }

    @Override
    public Optional<ScheduleProposal> findByIdAndUserId(UUID id, UUID userId) {
        return proposals.findByIdAndUserId(id, userId).map(entity -> entity.toDomain(assetIdsOf(id)));
    }

    @Override
    public List<ScheduleProposal> findByUserIdAndStatus(UUID userId, ProposalStatus status) {
        List<ScheduleProposalEntity> found = proposals.findByUserIdAndStatusOrderByCreatedAtDesc(userId, status.name());
        Map<UUID, List<UUID>> assetIds =
                assetIdsOf(found.stream().map(ScheduleProposalEntity::id).toList());
        return found.stream()
                .map(entity -> entity.toDomain(assetIds.getOrDefault(entity.id(), List.of())))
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

    private static List<InterpretationAssetEntity> linkEntities(UUID interpretationId, List<UUID> assetIds) {
        return IntStream.range(0, assetIds.size())
                .mapToObj(position ->
                        new InterpretationAssetEntity(interpretationId, assetIds.get(position), (short) position))
                .toList();
    }
}
