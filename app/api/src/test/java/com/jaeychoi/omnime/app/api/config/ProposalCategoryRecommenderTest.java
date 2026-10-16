package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.InMemoryScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.category.InMemoryRecommendedCategories;

/**
 * 추천은 제안이 만들어질 때 한 번 적어 둔 것을 그대로 꺼낸다(2026-10-16) — 그릴 때 다시 고르지 않는다. 그 종류가 지워졌거나 유형이 맞지
 * 않게 되면 추천 없음이다.
 */
class ProposalCategoryRecommenderTest {

    private static final UUID USER_ID = UUID.randomUUID();

    private final InMemoryScheduleCategoryRepository categories = new InMemoryScheduleCategoryRepository();
    private final InMemoryRecommendedCategories recommended = new InMemoryRecommendedCategories();
    private final ProposalCategoryRecommender recommender = new ProposalCategoryRecommender(recommended, categories);

    @Test
    void showsWhatWasWrittenDown() {
        ScheduleCategory trip = categories.save(
                ScheduleCategory.createUserCategory(USER_ID, "여행", "#F59E0B", CategoryType.ITINERARY, 1));
        ScheduleProposal proposal = itinerary();
        recommended.save(proposal.id(), trip.id(), 0.9, "category-1", Instant.EPOCH);

        assertThat(recommender.byProposal(USER_ID, List.of(proposal))).containsEntry(proposal.id(), trip.id());
    }

    /** 적어 두지 않은 제안(이 변경 전, 물었지만 고르지 않음)은 다시 고르지 않는다 — 종류가 하나뿐이어도. */
    @Test
    void recommendsNothingThatWasNotWrittenDown() {
        categories.save(ScheduleCategory.createUserCategory(USER_ID, "여행", "#F59E0B", CategoryType.ITINERARY, 1));

        assertThat(recommender.byProposal(USER_ID, List.of(itinerary()))).isEmpty();
    }

    /** 사용자 결정: 그 종류가 지워지면 추천 없음(다른 종류로 다시 고르지 않는다). */
    @Test
    void aDeletedCategoryLeavesNoRecommendation() {
        ScheduleCategory trip = categories.save(
                ScheduleCategory.createUserCategory(USER_ID, "여행", "#F59E0B", CategoryType.ITINERARY, 1));
        categories.save(ScheduleCategory.createUserCategory(USER_ID, "출장", "#6366F2", CategoryType.ITINERARY, 2));
        ScheduleProposal proposal = itinerary();
        recommended.save(proposal.id(), trip.id(), 0.9, "category-1", Instant.EPOCH);

        categories.deleteById(trip.id());
        recommended.categoryDeleted(trip.id());

        assertThat(recommender.byProposal(USER_ID, List.of(proposal))).isEmpty();
    }

    /** 종류의 유형이 바뀌어 제안의 유형과 맞지 않으면 낸 추천이 틀린 것이 된다 — 내지 않는다. */
    @Test
    void aCategoryOfAnotherTypeIsNotRecommended() {
        ScheduleCategory plain =
                categories.save(ScheduleCategory.createUserCategory(USER_ID, "나들이", "#6366F2", CategoryType.PLAIN, 0));
        ScheduleProposal proposal = itinerary();
        recommended.save(proposal.id(), plain.id(), 0.9, "category-1", Instant.EPOCH);

        assertThat(recommender.byProposal(USER_ID, List.of(proposal))).isEmpty();
    }

    private static ScheduleProposal itinerary() {
        return proposal(DraftCategoryKind.ITINERARY);
    }

    private static ScheduleProposal proposal(DraftCategoryKind kind) {
        OffsetDateTime start = OffsetDateTime.parse("2026-10-03T00:00:00+09:00");
        return ScheduleProposal.pending(
                USER_ID,
                null,
                ProposalType.CREATE,
                null,
                null,
                null,
                0.9,
                false,
                "다음 주 금요일부터 3박 4일 제주",
                List.of(),
                new ScheduleDraft(
                        "제주",
                        start,
                        null,
                        null,
                        null,
                        start.plusDays(4),
                        true,
                        null,
                        null,
                        null,
                        kind,
                        null,
                        null,
                        null,
                        null),
                InterpretationTrace.unknown());
    }
}
