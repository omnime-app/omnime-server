package com.jaeychoi.omnime.app.api.config;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.interpretation.proposal.SoleCategoryLookup;

import lombok.RequiredArgsConstructor;

/**
 * 그 성격의 종류가 꼭 하나일 때의 그 종류. {@code domain:interpretation}과 {@code domain:category}를 함께 아는 곳은
 * {@code app:api}뿐이라 여기에 둔다 — {@link ItineraryCategoryIds}와 같은 꼴이다.
 */
@RequiredArgsConstructor
final class SoleCategoryIds implements SoleCategoryLookup {

    private final ScheduleCategoryRepository categories;

    @Override
    public Optional<UUID> soleFor(UUID userId, DraftCategoryKind kind) {
        CategoryType type = typeOf(kind);
        List<ScheduleCategory> matching = categories.findAllByUserId(userId).stream()
                .filter(category -> category.type() == type)
                .toList();
        return matching.size() == 1 ? Optional.of(matching.getFirst().id()) : Optional.empty();
    }

    /**
     * 두 도메인이 같은 다섯 값을 각자 들고 있다. 이름으로 옮기는 것이 성립하는 이유는 값이 같기 때문이므로, 한쪽에 값을 더할 때
     * 다른 쪽도 함께 더해야 한다 — 그러지 않으면 여기서 죽는다. 모르는 성격은 {@link CategoryType#PLAIN}이다.
     */
    static CategoryType typeOf(DraftCategoryKind kind) {
        return kind == null ? CategoryType.PLAIN : CategoryType.valueOf(kind.name());
    }
}
