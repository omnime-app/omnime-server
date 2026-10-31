package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import com.jaeychoi.omnime.domain.assistant.action.PendingAction;
import com.jaeychoi.omnime.domain.assistant.action.PendingActions;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.interpretation.proposal.RejectScheduleProposal;

import lombok.RequiredArgsConstructor;

/**
 * 아직 기다리는 카드를 닫는다("그거 넣지 마", "그거 하지 마") — 사용자가 카드의 "무시"를 누른 것과 같다. 일정 제안 카드(p1)든 확인 카드(a1)든 이
 * 도구 하나다(2026-10-31 역할 점검 Q1) — 모델이 카드 종류로 도구를 고르지 않게. 닫은 턴이 함께 적혀 대화의 그 턴에 "‘미용실’을 넣지 않았어요"·
 * "앞 카드를 닫았어요"가 그려진다. 카드는 이 대화에서 내준 참조로만 가리키고, 그사이 정해진 카드는 닫지 않는다.
 *
 * <ul>
 *   <li>일정 제안 카드({@code proposal}): 이미 넣은 카드면 까닭과 그 카드가 만든 일정을 돌려준다({@link SettledCards}). 넣은 일정을 지우려면 그
 *       일정으로 {@code propose_cancel}이다. 일정 제안 카드를 닫는 것은 일정·모임 에이전트뿐이다 — 근무 에이전트는 묶기 전처럼 확인 카드만 닫는다.
 *   <li>확인 카드({@code card}): 사람이 카드의 [수정하기]로 연 앱 화면에서 저장해 닫힌 카드({@code DONE_IN_APP})는 {@value #DONE_IN_APP}로
 *       알린다 — 그만둔 것이 아니라 사람이 앱에서 한 것이라, 모델이 "거절했다"로 읽지 않게. 고쳐 말한 것("아니 ‘러닝크루’로")은 닫기가 아니라 같은
 *       도구를 고친 값으로 다시 부르는 것이다 — 서버가 앞 카드를 닫는다.
 * </ul>
 *
 * <p>남의 글을 읽은 턴에는 닫지 않는다({@link AutoApply#refusedWhenTainted}) — 결과는 {@code READ_OTHERS_TEXT}와 "사람이 그 카드의 버튼으로 닫으면
 * 된다"이다. 닫기 카드를 따로 두지 않는다: 기다리는 카드에 이미 닫는 버튼이 있다.
 */
@RequiredArgsConstructor
public final class DismissCardTool implements AgentTool {
    static final String ALREADY_DECIDED = "ALREADY_DECIDED";
    static final String DONE_IN_APP = "ALREADY_DONE_BY_THE_USER_IN_THE_APP";
    /** 일정 제안 카드를 닫을 수 있는 에이전트 — 묶기 전 {@code dismiss_proposal}을 든 쪽이다. */
    private static final Set<String> PROPOSAL_CLOSERS =
            Set.of(AssistantAgents.SCHEDULE.key(), AssistantAgents.TEAM.key());

    private static final ToolSpec SPEC = new ToolSpec(
            "dismiss_card",
            "Close a waiting card the user no longer wants (e.g. 그거 넣지 마): give proposal for a new-schedule card "
                    + "(p1) or card for a confirm card (a1), one of the two. Does nothing else.",
            List.of(
                    ToolParam.optionalRef("proposal", AssistantKinds.PROPOSAL, "the waiting new-schedule card"),
                    ToolParam.optionalRef("card", AssistantKinds.ACTION, "the waiting confirm card")),
            "카드 닫는 중");

    private final RejectScheduleProposal rejectProposals;
    private final SettledCards settled;
    private final Supplier<PendingActions> actions;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        Optional<UUID> proposal = input.optionalRef("proposal");
        Optional<UUID> card = input.optionalRef("card");
        if (proposal.isPresent() == card.isPresent()) {
            throw ToolRejectedException.invalidInput("give exactly one of proposal (p1) or card (a1)");
        }
        if (proposal.isPresent() && !PROPOSAL_CLOSERS.contains(context.agentKey())) {
            throw ToolRejectedException.invalidInput("this agent closes only confirm cards: give card (a1)");
        }
        Optional<ToolOutput> refused = AutoApply.refusedWhenTainted(context, "not_dismissed");
        if (refused.isPresent()) {
            return refused.get();
        }
        return proposal.isPresent() ? dismissProposal(proposal.get(), context) : dismissCard(card.get(), context);
    }

    private ToolOutput dismissProposal(UUID card, ToolContext context) {
        Optional<ToolOutput> notWaiting = settled.outcomeOf(context, card, "not_dismissed");
        if (notWaiting.isPresent()) {
            return notWaiting.get();
        }
        UUID request = context.requestId().orElse(null);
        boolean closed =
                request != null && rejectProposals.dismiss(context.principal().userId(), card, request);
        return closed ? ToolOutput.note("dismissed", true) : ToolOutput.note("not_dismissed", ALREADY_DECIDED);
    }

    private ToolOutput dismissCard(UUID card, ToolContext context) {
        UUID request = context.requestId().orElse(null);
        UUID userId = context.principal().userId();
        boolean closed = request != null && actions.get().dismiss(userId, card, request);
        if (closed) {
            return ToolOutput.note("dismissed", true);
        }
        boolean doneInApp = actions.get()
                .find(userId, card)
                .flatMap(PendingAction::closure)
                .filter(closure -> closure.reason() == PendingAction.Closure.Reason.DONE_IN_APP)
                .isPresent();
        return ToolOutput.note("not_dismissed", doneInApp ? DONE_IN_APP : ALREADY_DECIDED);
    }
}
