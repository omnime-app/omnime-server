package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.InMemoryScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.category.RecommendCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;

/** 새 여정 제안은 사용자의 여정 종류를 권한다. 여정 종류가 없으면 권하지 않는다 — 수락하면 코스가 메모로 간다. */
class ProposalCategoryRecommenderTest {

    private static final UUID USER_ID = UUID.randomUUID();

    private final InMemoryScheduleCategoryRepository categories = new InMemoryScheduleCategoryRepository();
    private final ProposalCategoryRecommender recommender =
            new ProposalCategoryRecommender(new RecommendCategory(categories, userId -> Map.of()));

    @Test
    void anItineraryProposalRecommendsTheUsersItineraryCategory() {
        categories.save(ScheduleCategory.createUserCategory(USER_ID, "나들이", "#6366F2", CategoryType.PLAIN, 0));
        ScheduleCategory trip = categories.save(
                ScheduleCategory.createUserCategory(USER_ID, "여행", "#F59E0B", CategoryType.ITINERARY, 1));
        ScheduleProposal proposal = itinerary();

        assertThat(recommender.byProposal(USER_ID, List.of(proposal))).containsEntry(proposal.id(), trip.id());
    }

    @Test
    void recommendsNothingWithoutAnItineraryCategory() {
        categories.save(ScheduleCategory.createUserCategory(USER_ID, "나들이", "#6366F2", CategoryType.PLAIN, 0));

        assertThat(recommender.byProposal(USER_ID, List.of(itinerary()))).isEmpty();
    }

    /** 일반 일정도 그 종류가 하나뿐이면 권한다 — 자동으로 넣을 때 그 종류로 넣는 것과 같은 뿌리다. 여럿이면 권하지 않는다. */
    @Test
    void aPlainProposalRecommendsTheSolePlainCategoryOnly() {
        ScheduleCategory meeting =
                categories.save(ScheduleCategory.createUserCategory(USER_ID, "약속", "#6366F2", CategoryType.PLAIN, 0));
        ScheduleProposal proposal = proposal(DraftCategoryKind.PLAIN);

        assertThat(recommender.byProposal(USER_ID, List.of(proposal))).containsEntry(proposal.id(), meeting.id());

        categories.save(ScheduleCategory.createUserCategory(USER_ID, "업무", "#F59E0B", CategoryType.PLAIN, 1));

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
