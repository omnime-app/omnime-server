package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.InMemoryScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.Decision;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionQuestion;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionRequest;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptSource;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiUsage;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.category.InMemoryRecommendedCategories;

/**
 * 새 일정 제안의 종류 추천(2026-10-16) — 하나뿐이면 묻지 않고, 둘 이상이면 Jev가 고르고, 확신이 낮거나 "맞는 것 없음"이면 비운다.
 * 한 번 적은 것은 다시 적지 않는다.
 */
class DecidedProposalCategoriesTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-10-16T12:00:00Z");

    private final InMemoryScheduleCategoryRepository categories = new InMemoryScheduleCategoryRepository();
    private final InMemoryRecommendedCategories recommended = new InMemoryRecommendedCategories();
    private final List<DecisionRequest> asked = new ArrayList<>();
    private String choice = "회의";
    private double confidence = 0.9;
    private RuntimeException failure;

    private DecidedProposalCategories recommender() {
        return new DecidedProposalCategories(
                categories,
                request -> {
                    asked.add(request);
                    if (failure != null) {
                        throw failure;
                    }
                    return new Decision(
                            Map.of("category", new Decision.Answer(choice, confidence, null)),
                            "typesafe/jev-1.13-20260917",
                            AiUsage.unreported());
                },
                PromptSource.bundled(),
                recommended,
                0.5,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void asksJevAmongTheCategoriesOfThatType() {
        ScheduleCategory meeting = plain("회의", 0);
        plain("약속", 1);
        plain("병원", 2);
        categories.save(ScheduleCategory.createUserCategory(USER_ID, "업무", "#F59E0B", CategoryType.TODO, 3));
        ScheduleProposal proposal = proposal("팀 주간 회의", DraftCategoryKind.PLAIN);

        recommender().recommendFor(USER_ID, List.of(proposal), false);

        assertThat(recommended.rows().get(proposal.id()).categoryId()).isEqualTo(meeting.id());
        DecisionRequest request = asked.getFirst();
        assertThat(request.state()).isEqualTo("팀 주간 회의");
        assertThat(((DecisionQuestion.Choice) request.questions().get("category")).options())
                .containsOnlyKeys("회의", "약속", "병원", "NONE");
        assertThat(request.caller()).hasValueSatisfying(caller -> {
            assertThat(caller.userId()).isEqualTo(USER_ID);
            assertThat(caller.prompt()).isEqualTo("category-2026-10-16");
        });
    }

    /** 하나뿐이면 물을 것이 없다 — 부르지 않고 그것을 적는다. */
    @Test
    void theSoleCategoryNeedsNoQuestion() {
        ScheduleCategory meeting = plain("회의", 0);
        ScheduleProposal proposal = proposal("팀 주간 회의", DraftCategoryKind.PLAIN);

        recommender().recommendFor(USER_ID, List.of(proposal), false);

        assertThat(asked).isEmpty();
        assertThat(recommended.rows().get(proposal.id()).categoryId()).isEqualTo(meeting.id());
    }

    /** 빗나간 추천은 없는 추천보다 나쁘다 — 확신이 낮거나 "맞는 것 없음"이면 비워 두되, 물었다는 것은 남긴다(다시 묻지 않게). */
    @Test
    void leavesItEmptyWhenUnsureOrNothingFits() {
        plain("회의", 0);
        plain("약속", 1);
        ScheduleProposal unsure = proposal("스타트업 네트워킹 행사", DraftCategoryKind.PLAIN);
        ScheduleProposal none = proposal("일요일 콘서트", DraftCategoryKind.PLAIN);

        confidence = 0.39;
        recommender().recommendFor(USER_ID, List.of(unsure), false);
        choice = "NONE";
        confidence = 0.8;
        recommender().recommendFor(USER_ID, List.of(none), false);

        assertThat(recommended.rows().get(unsure.id()).categoryId()).isNull();
        assertThat(recommended.rows().get(none.id()).categoryId()).isNull();
    }

    /** Jev를 부르지 못하면 그 제안만 추천 없이 지나간다. */
    @Test
    void aFailedCallLeavesNoRecommendation() {
        plain("회의", 0);
        plain("약속", 1);
        failure = new IllegalStateException("timeout");
        ScheduleProposal proposal = proposal("팀 주간 회의", DraftCategoryKind.PLAIN);

        recommender().recommendFor(USER_ID, List.of(proposal), false);

        assertThat(recommended.rows()).doesNotContainKey(proposal.id());
    }

    /** 그 유형의 종류가 없으면 고를 것이 없다. 이미 반영된 제안·새 일정이 아닌 제안은 보지 않는다. */
    @Test
    void skipsWhatHasNothingToRecommend() {
        plain("회의", 0);
        ScheduleProposal trip = proposal("제주", DraftCategoryKind.ITINERARY);
        ScheduleProposal accepted = proposal("팀 주간 회의", DraftCategoryKind.PLAIN).accepted();

        recommender().recommendFor(USER_ID, List.of(trip, accepted), false);

        assertThat(recommended.rows()).isEmpty();
        assertThat(asked).isEmpty();
    }

    private ScheduleCategory plain(String name, int order) {
        return categories.save(
                ScheduleCategory.createUserCategory(USER_ID, name, "#6366F2", CategoryType.PLAIN, order));
    }

    private static ScheduleProposal proposal(String title, DraftCategoryKind kind) {
        OffsetDateTime start = OffsetDateTime.parse("2026-10-17T15:00:00+09:00");
        return ScheduleProposal.pending(
                USER_ID,
                null,
                ProposalType.CREATE,
                null,
                null,
                null,
                0.9,
                false,
                title,
                List.of(),
                new ScheduleDraft(
                        title,
                        start,
                        null,
                        null,
                        null,
                        start.plusHours(1),
                        false,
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
