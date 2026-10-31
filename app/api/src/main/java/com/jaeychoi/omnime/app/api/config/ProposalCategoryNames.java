package com.jaeychoi.omnime.app.api.config;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.RecommendCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.interpretation.proposal.CategoryNameLookup;

import lombok.RequiredArgsConstructor;

/**
 * 변경이 말한 종류 이름("운동으로 옮겨줘")을 사용자의 종류로 맞춘다. 새 일정에 종류를 추천할 때와 같은 규칙을 쓴다
 * ({@link RecommendCategory.Recommendations#named}) — 규칙이 둘이면 같은 말이 경로마다 다른 종류가 된다.
 * {@code domain:interpretation}과 {@code domain:category}를 함께 아는 곳이 {@code app:api}뿐이라 여기 둔다.
 *
 * <p><b>이름이 아니라 성격({@code TODO}·{@code CHALLENGE}…)이 오면</b> 그 성격의 종류를 새 일정 추천과 같은 규칙으로 고른다
 * (하나뿐이면 그것, 여럿이면 많이 쓴 것 — 일반 일정은 비운다, 갈리면 비운다). 분석 지시문은 일정의 종류를 성격으로 보여 주고 고칠 것도 성격으로
 * 답한다. 같은 이름의 종류가 있으면 이름이 이긴다.
 *
 * <p><b>근무 종류는 맞추지 않는다.</b> 일반 일정의 변경은 근무 시간대를 싣지 못하므로 근무 종류로 옮기면 받아들일 때 막힌다
 * ({@code ShiftTypes#requireShiftTypeOnMove}). 근무는 근무 에이전트의 도구가 시간대와 함께 다룬다.
 */
@RequiredArgsConstructor
final class ProposalCategoryNames implements CategoryNameLookup {

    private final RecommendCategory recommend;

    @Override
    public Optional<UUID> categoryNamed(UUID userId, String name) {
        RecommendCategory.Recommendations all = recommend.forUser(userId);
        // 근무 종류는 후보가 아니다 — 근무 시간대 없이 근무 종류로 옮길 수 없고(400 SHIFT_TYPE_REQUIRED), 근무는 근무 에이전트가 맡는다.
        RecommendCategory.Recommendations recommendations = new RecommendCategory.Recommendations(
                all.all().stream()
                        .filter(category -> category.type() != CategoryType.SHIFT)
                        .toList(),
                all.counts());
        return recommendations
                .named(name)
                .or(() -> typeNamed(name).flatMap(type -> recommendations.pick(type, List.of())))
                .map(ScheduleCategory::id);
    }

    private static Optional<CategoryType> typeNamed(String name) {
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }
        String wanted = name.strip().toUpperCase(Locale.ROOT);
        for (CategoryType type : CategoryType.values()) {
            if (type.name().equals(wanted)) {
                return Optional.of(type);
            }
        }
        return Optional.empty();
    }
}
