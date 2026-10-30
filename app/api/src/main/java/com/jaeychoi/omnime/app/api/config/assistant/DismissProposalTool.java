package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.interpretation.proposal.RejectScheduleProposal;

import lombok.RequiredArgsConstructor;

/**
 * 아직 기다리는 카드를 닫는다("그거 넣지 마", "아니 그거 말고") — 사용자가 카드의 "무시"를 누른 것과 같다. 닫은 턴이 함께 적혀 대화의 그
 * 턴에 "‘미용실’을 넣지 않았어요"가 그려진다. 카드는 이 대화에서 내준 참조(p1)로만 가리키고, 그사이 정해진 카드는 닫지 않는다
 * — 이미 넣은 카드면 까닭과 그 카드가 만든 일정을 돌려준다({@link SettledCards}). 넣은 일정을 지우려면 그 일정으로 {@code propose_cancel}이다.
 *
 * <p>남의 글을 읽은 턴에는 닫지 않는다({@link AutoApply#refusedWhenTainted}) — 결과는 {@code READ_OTHERS_TEXT}와 "사람이 그 카드의 버튼으로 닫으면
 * 된다"이다. 닫기 카드를 따로 두지 않는다: 기다리는 카드에 이미 닫는 버튼이 있다.
 */
@RequiredArgsConstructor
public final class DismissProposalTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "dismiss_proposal",
            "Close a card from earlier that is still waiting for confirmation, when the user no longer wants it "
                    + "(e.g. 그거 넣지 마). Does nothing to the calendar.",
            List.of(ToolParam.ref("proposal", AssistantKinds.PROPOSAL, "the waiting card")),
            "카드 닫는 중");

    private final RejectScheduleProposal rejectProposals;
    private final SettledCards settled;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        Optional<ToolOutput> refused = AutoApply.refusedWhenTainted(context, "not_dismissed");
        if (refused.isPresent()) {
            return refused.get();
        }
        UUID card = input.ref("proposal");
        Optional<ToolOutput> notWaiting = settled.outcomeOf(context, card, "not_dismissed");
        if (notWaiting.isPresent()) {
            return notWaiting.get();
        }
        UUID request = context.requestId().orElse(null);
        boolean closed =
                request != null && rejectProposals.dismiss(context.principal().userId(), card, request);
        return closed ? ToolOutput.note("dismissed", true) : ToolOutput.note("not_dismissed", "ALREADY_DECIDED");
    }
}
