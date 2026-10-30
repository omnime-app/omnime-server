package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import com.jaeychoi.omnime.domain.assistant.action.PendingAction;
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
 *
 * <p>사람이 카드의 [수정하기]로 연 앱 화면에서 저장해 닫힌 카드({@code DONE_IN_APP})는 {@value #DONE_IN_APP}로 알린다 — 그만둔 것이
 * 아니라 사람이 앱에서 한 것이라, 모델이 "거절했다"로 읽지 않게.
 *
 * <p>남의 글을 읽은 턴에는 닫지 않는다({@link AutoApply#refusedWhenTainted}) — 결과는 {@code READ_OTHERS_TEXT}와 "사람이 그 카드의 버튼으로 닫으면
 * 된다"이다. 닫기 카드를 따로 두지 않는다: 기다리는 카드에 이미 닫는 버튼이 있다.
 */
@RequiredArgsConstructor
public final class DismissCardTool implements AgentTool {
    static final String ALREADY_DECIDED = "ALREADY_DECIDED";
    static final String DONE_IN_APP = "ALREADY_DONE_BY_THE_USER_IN_THE_APP";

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
        Optional<ToolOutput> refused = AutoApply.refusedWhenTainted(context, "not_dismissed");
        if (refused.isPresent()) {
            return refused.get();
        }
        UUID request = context.requestId().orElse(null);
        UUID userId = context.principal().userId();
        UUID card = input.ref("card");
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
