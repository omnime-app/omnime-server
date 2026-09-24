package com.jaeychoi.omnime.app.api.config;

import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.category.RecommendCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.interpretation.proposal.CategoryNameLookup;

import lombok.RequiredArgsConstructor;

/**
 * 변경이 말한 종류 이름("운동으로 옮겨줘")을 사용자의 종류로 맞춘다. 새 일정에 종류를 추천할 때와 같은 규칙을 쓴다
 * ({@link RecommendCategory.Recommendations#named}) — 규칙이 둘이면 같은 말이 경로마다 다른 종류가 된다.
 * {@code domain:interpretation}과 {@code domain:category}를 함께 아는 곳이 {@code app:api}뿐이라 여기 둔다.
 */
@RequiredArgsConstructor
final class ProposalCategoryNames implements CategoryNameLookup {

    private final RecommendCategory recommend;

    @Override
    public Optional<UUID> categoryNamed(UUID userId, String name) {
        return recommend.forUser(userId).named(name).map(ScheduleCategory::id);
    }
}
