package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import com.jaeychoi.omnime.domain.assistant.action.PendingActions;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;

import lombok.RequiredArgsConstructor;

/**
 * 기다리는 확인 카드를 닫는다("그거 하지 마") — {@link DismissProposalTool}의 확인 카드 판이다. 카드는 이 대화에서 내준 참조(a1)로만
 * 가리키고, 그사이 정해진 카드는 닫지 않는다({@code ALREADY_DECIDED}). 닫은 턴이 적혀 대화의 그 턴에 "앞 카드를 닫았어요"가 그려진다.
 * 고쳐 말한 것("아니 ‘러닝크루’로")은 닫기가 아니라 같은 도구를 고친 값으로 다시 부르는 것이다 — 서버가 앞 카드를 닫는다.
 */
@RequiredArgsConstructor
public final class DismissCardTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "dismiss_card",
            "Close a confirm card from earlier (a ref such as a1) that is still waiting, when the user no longer wants it. "
                    + "Does nothing else.",
            List.of(ToolParam.ref("card", AssistantKinds.ACTION, "the waiting confirm card")),
            "카드 닫는 중");

    private final Supplier<PendingActions> actions;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        UUID request = context.requestId().orElse(null);
        boolean closed =
                request != null && actions.get().dismiss(context.principal().userId(), input.ref("card"), request);
        return closed ? ToolOutput.note("dismissed", true) : ToolOutput.note("not_dismissed", "ALREADY_DECIDED");
    }
}
