package com.jaeychoi.omnime.app.api.config;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.category.RecommendedCategories;

import lombok.RequiredArgsConstructor;

/**
 * 제안마다 적어 둔 추천 종류를 꺼낸다. 추천은 제안이 만들어질 때 한 번 정해 적는다({@link DecidedProposalCategories}, 2026-10-16) — 여기서는
 * 다시 고르지 않는다.
 *
 * <p><b>적어 둔 종류가 지금도 맞을 때만 낸다.</b> 그 사이 종류가 지워졌으면 저장소가 이미 비웠고, 종류의 유형이 바뀌어 제안의 유형과
 * 맞지 않으면 여기서 뺀다 — 둘 다 추천 없음이다(다른 종류로 다시 고르지 않는다).
 */
@Component
@RequiredArgsConstructor
public class ProposalCategoryRecommender {

    private final RecommendedCategories recommended;
    private final ScheduleCategoryRepository categories;

    /**
     * 제안마다 추천할 카테고리. 추천할 것이 없는 제안은 <b>키가 없다</b>.
     *
     * <p><b>목록은 한 번만 읽는다.</b> 인박스는 제안 스무 건을 한꺼번에 그린다 — 적어 둔 줄과 사람의 종류를 한 번씩만 읽는다.
     */
    public Map<UUID, UUID> byProposal(UUID userId, List<ScheduleProposal> proposals) {
        List<ScheduleProposal> creates = proposals.stream()
                .filter(proposal -> proposal.type() == ProposalType.CREATE)
                .toList();
        if (creates.isEmpty()) {
            return Map.of();
        }
        Map<UUID, UUID> stored = recommended.categoryIdsOf(
                creates.stream().map(ScheduleProposal::id).toList());
        if (stored.isEmpty()) {
            return Map.of();
        }
        Map<UUID, CategoryType> typeById = categories.findAllByUserId(userId).stream()
                .collect(Collectors.toMap(ScheduleCategory::id, ScheduleCategory::type));
        Map<UUID, UUID> result = new HashMap<>();
        for (ScheduleProposal proposal : creates) {
            UUID categoryId = stored.get(proposal.id());
            if (categoryId != null && typeById.get(categoryId) == typeOf(proposal)) {
                result.put(proposal.id(), categoryId);
            }
        }
        return result;
    }

    /** 자동 반영이 쓰는 것과 같은 옮기기다({@link SoleCategoryIds}) — 둘이 갈리면 자동으로 넣은 종류와 권한 종류가 다르다. */
    private static CategoryType typeOf(ScheduleProposal proposal) {
        return SoleCategoryIds.typeOf(proposal.proposedSchedule().kind());
    }
}
