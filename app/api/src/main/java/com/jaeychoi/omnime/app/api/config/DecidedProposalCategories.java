package com.jaeychoi.omnime.app.api.config;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.Decision;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionQuestion;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionRequest;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptCatalog;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptSource;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiCaller;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.category.RecommendProposalCategories;
import com.jaeychoi.omnime.domain.interpretation.proposal.category.RecommendedCategories;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 새 일정 제안을 사용자의 어느 종류에 미리 골라 둘지 보기 고르기 모델({@code DecisionGateway}, 지금은 Jev)에게 묻고 적어 둔다(2026-10-16 결정 — 예전 규칙은 18/60, Jev는 57/60).
 * {@code domain:interpretation}과 {@code domain:category}를 함께 아는 곳은 {@code app:api}뿐이라 여기 둔다.
 *
 * <ul>
 *   <li>그 유형의 종류가 없으면 적지 않는다 — 고를 것이 없다
 *   <li>하나뿐이면 묻지 않고 그것(확신 1)
 *   <li>둘 이상이면 모델이 그 종류들과 "맞는 것 없음" 중에서 고른다. 확신이 {@code minConfidence} 아래거나 "맞는 것 없음"이면 비워 둔다
 *       — 빗나간 추천은 없는 추천보다 나쁘다
 * </ul>
 *
 * <p>모델을 부르지 못하면 그 제안은 적지 않는다(추천 없음). 해석은 그대로 끝난다.
 */
@Slf4j
@RequiredArgsConstructor
final class DecidedProposalCategories implements RecommendProposalCategories {

    static final String NONE = "NONE";
    private static final String QUESTION = "category";

    private final ScheduleCategoryRepository categories;
    private final DecisionGateway decisions;
    private final PromptSource prompts;
    private final RecommendedCategories recommended;
    private final double minConfidence;
    private final Clock clock;

    @Override
    public void recommendFor(UUID userId, List<ScheduleProposal> proposals, boolean automatic) {
        List<ScheduleProposal> waiting = proposals.stream()
                .filter(proposal -> proposal.type() == ProposalType.CREATE)
                .filter(proposal -> proposal.status() == ProposalStatus.PENDING)
                .toList();
        if (waiting.isEmpty()) {
            return;
        }
        List<ScheduleCategory> all = categories.findAllByUserId(userId);
        PromptCatalog catalog = prompts.current();
        for (ScheduleProposal proposal : waiting) {
            CategoryType type =
                    SoleCategoryIds.typeOf(proposal.proposedSchedule().kind());
            List<ScheduleCategory> candidates =
                    all.stream().filter(category -> category.type() == type).toList();
            if (candidates.isEmpty()) {
                continue;
            }
            if (candidates.size() == 1) {
                recommended.save(proposal.id(), candidates.getFirst().id(), 1, null, clock.instant());
                continue;
            }
            try {
                ask(userId, proposal, candidates, catalog, automatic);
            } catch (RuntimeException failed) {
                log.warn("category recommendation skipped for proposal {}: {}", proposal.id(), failed.toString());
            }
        }
    }

    private void ask(
            UUID userId,
            ScheduleProposal proposal,
            List<ScheduleCategory> candidates,
            PromptCatalog catalog,
            boolean automatic) {
        String version = catalog.version(QUESTION);
        Map<String, String> options = new LinkedHashMap<>();
        Map<String, UUID> idsByName = new LinkedHashMap<>();
        for (ScheduleCategory category : candidates) {
            if (idsByName.putIfAbsent(category.name(), category.id()) == null) {
                options.put(category.name(), null);
            }
        }
        options.put(NONE, catalog.text("category-none").strip());
        Decision decision = decisions.decide(new DecisionRequest(
                stateOf(proposal),
                Map.of(
                        QUESTION,
                        new DecisionQuestion.Choice(catalog.text(QUESTION).strip(), options)),
                Optional.of(new AiCaller(userId, version, automatic))));
        Decision.Answer answer = decision.answer(QUESTION)
                .orElseThrow(() -> new IllegalStateException("decision has no category answer"));
        UUID chosen = answer.confidence() >= minConfidence ? idsByName.get(answer.choice()) : null;
        recommended.save(proposal.id(), chosen, answer.confidence(), version, clock.instant());
    }

    /** 시험과 같은 모양 — 일정 이름. 이름이 비면 사용자가 보낸 말. */
    private static String stateOf(ScheduleProposal proposal) {
        String title = proposal.proposedSchedule().title();
        return title == null || title.isBlank() ? proposal.originalMessage() : title.strip();
    }
}
