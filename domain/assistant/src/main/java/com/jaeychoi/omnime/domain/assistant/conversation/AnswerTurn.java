package com.jaeychoi.omnime.domain.assistant.conversation;

import java.time.Clock;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.AgentCatalog;
import com.jaeychoi.omnime.domain.assistant.AgentDefinition;
import com.jaeychoi.omnime.domain.assistant.AgentMessage;
import com.jaeychoi.omnime.domain.assistant.AgentOutcome;
import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;
import com.jaeychoi.omnime.domain.assistant.AgentRunner;
import com.jaeychoi.omnime.domain.assistant.tool.RunTrail;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;

import lombok.RequiredArgsConstructor;

/**
 * 사람의 말 한 턴에 답한다 — 이어 갈 대화를 열고, 앞 줄을 실어 에이전트를 돌리고, 이번 턴의 줄을 남긴다.
 *
 * <p>신원은 부르는 쪽이 이미 확인한 것({@link AgentPrincipal})만 받는다. 대화도 참조도 그 사람 것만 열린다.
 *
 * <p>누가 맡을지는 앞문({@link TurnRouter})이 먼저 고른다. 바로 맡은 전문 에이전트도 같은 대화의 앞 줄을 받는다 — 이 턴의 주인이라서.
 */
@RequiredArgsConstructor
public final class AnswerTurn {
    private final OpenConversation conversations;
    private final ConversationStore store;
    private final AgentRunner runner;
    private final AgentCatalog agents;
    private final Clock clock;
    private final TurnRouter router;

    /**
     * @param produced 이번 턴이 만든 것(제안 등) — 부른 쪽이 앱에 알린다
     */
    public record Turn(
            UUID conversationId,
            Optional<String> answer,
            List<RunTrail.Produced> produced,
            AgentOutcome.Ending ending,
            String route) {}

    public Turn answer(
            AgentPrincipal principal,
            ZoneId zone,
            String agentKey,
            String text,
            Optional<String> source,
            Optional<UUID> requestId) {
        OpenConversation.Opened opened = conversations.open(principal.userId(), principal.channel(), zone);
        UUID conversationId = opened.conversation().id();
        TurnRouter.Route route = router.route(principal, agentKey, opened.history(), text);
        if (route.fixedAnswer().isPresent()) {
            String answer = route.fixedAnswer().get();
            store.append(
                    conversationId,
                    principal.userId(),
                    route.agentKey(),
                    List.of(AgentMessage.user(text), AgentMessage.assistant(answer, List.of())),
                    clock.instant());
            return new Turn(
                    conversationId, Optional.of(answer), List.of(), AgentOutcome.Ending.ANSWERED, route.reason());
        }
        AgentDefinition agent = agents.require(route.agentKey());
        ToolContext context =
                ToolContext.root(principal, conversationId, agent.key()).forTurn(text, source, requestId);
        AgentOutcome outcome = runner.run(agent, context, opened.history(), text);
        store.append(conversationId, principal.userId(), agent.key(), outcome.added(), clock.instant());
        return new Turn(conversationId, outcome.answer(), context.trail().all(), outcome.ending(), route.reason());
    }
}
