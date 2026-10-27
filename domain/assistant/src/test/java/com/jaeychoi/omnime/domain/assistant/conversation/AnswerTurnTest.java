package com.jaeychoi.omnime.domain.assistant.conversation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.assistant.AgentCatalog;
import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.AgentDefinition;
import com.jaeychoi.omnime.domain.assistant.AgentLimits;
import com.jaeychoi.omnime.domain.assistant.AgentMessage;
import com.jaeychoi.omnime.domain.assistant.AgentModelReply;
import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;
import com.jaeychoi.omnime.domain.assistant.AgentProgress;
import com.jaeychoi.omnime.domain.assistant.AgentRunner;
import com.jaeychoi.omnime.domain.assistant.InMemoryConversationRefs;
import com.jaeychoi.omnime.domain.assistant.ScriptedAgentModel;
import com.jaeychoi.omnime.domain.assistant.tool.ToolGate;

/** 앞문이 고른 대로 맡긴다 — 정해 둔 답은 모델 없이, 바로 맡은 에이전트도 같은 대화의 앞 줄을 받는다. 이번 턴의 줄은 맡은 쪽 이름으로 남는다. */
class AnswerTurnTest {
    private static final Instant NOW = Instant.parse("2026-11-02T00:00:00Z");
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private final UUID user = UUID.randomUUID();
    private final AgentDefinition guide =
            new AgentDefinition("guide", "g", Set.of(), new AgentLimits(3, 2, 3, 500), true);
    private final AgentDefinition schedule =
            new AgentDefinition("schedule", "s", Set.of(), new AgentLimits(3, 2, 3, 500), true);
    private final ScriptedAgentModel model = new ScriptedAgentModel();
    private final List<String> appendedBy = new ArrayList<>();
    private final List<AgentMessage> stored =
            new ArrayList<>(List.of(AgentMessage.user("목요일에 뭐 있어?"), AgentMessage.assistant("치과가 있어요.", List.of())));

    private final ConversationStore store = new ConversationStore() {
        private final AgentConversation conversation =
                new AgentConversation(UUID.randomUUID(), user, AgentChannel.APP, NOW, NOW);

        @Override
        public Optional<AgentConversation> latest(UUID userId, AgentChannel channel) {
            return Optional.of(conversation);
        }

        @Override
        public AgentConversation start(UUID userId, AgentChannel channel, Instant at) {
            return conversation;
        }

        @Override
        public void append(
                UUID conversationId, UUID ownerId, String agentKey, List<AgentMessage> messages, Instant at) {
            appendedBy.add(agentKey);
            stored.addAll(messages);
        }

        @Override
        public List<AgentMessage> lastMessages(UUID conversationId, UUID ownerId, int limit) {
            return List.copyOf(stored);
        }

        @Override
        public int deleteInactiveSince(Instant before) {
            return 0;
        }
    };

    private AnswerTurn turn(TurnRouter router) {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        ToolGate gate = new ToolGate(
                List.of(),
                new InMemoryConversationRefs(),
                (p, k, id) -> false,
                entry -> {},
                new com.fasterxml.jackson.databind.ObjectMapper());
        return new AnswerTurn(
                new OpenConversation(store, clock, Duration.ofHours(1), 6000),
                store,
                new AgentRunner(model, gate, (key, context) -> "prompt " + key, AgentProgress.NONE),
                AgentCatalog.of(guide, schedule),
                clock,
                router);
    }

    @Test
    void aFixedAnswerNeedsNoModelAndIsStillRemembered() {
        AnswerTurn.Turn answered = turn((principal, key, history, text) ->
                        TurnRouter.Route.answered(key, "일정에 관한 일을 도와드릴 수 있어요.", "fixed"))
                .answer(
                        AgentPrincipal.of(user, AgentChannel.APP),
                        SEOUL,
                        "guide",
                        "오늘 저녁 뭐 먹지?",
                        Optional.empty(),
                        Optional.empty());

        assertThat(answered.answer()).contains("일정에 관한 일을 도와드릴 수 있어요.");
        assertThat(answered.route()).isEqualTo("fixed");
        assertThat(model.requests()).isEmpty();
        assertThat(stored).extracting(AgentMessage::text).endsWith("오늘 저녁 뭐 먹지?", "일정에 관한 일을 도와드릴 수 있어요.");
    }

    @Test
    void aSpecialistThatTakesTheTurnDirectlyGetsTheConversationSoFar() {
        model.then(AgentModelReply.answer("목요일 치과를 10시 30분으로 바꾸는 제안을 만들었어요."));

        AnswerTurn.Turn answered = turn((principal, key, history, text) ->
                        TurnRouter.Route.to("schedule", "schedule-direct"))
                .answer(
                        AgentPrincipal.of(user, AgentChannel.APP),
                        SEOUL,
                        "guide",
                        "그거 30분 미루자",
                        Optional.empty(),
                        Optional.empty());

        assertThat(model.requests()).singleElement().satisfies(request -> {
            assertThat(request.agentKey()).isEqualTo("schedule");
            assertThat(request.messages()).extracting(AgentMessage::text).startsWith("목요일에 뭐 있어?", "치과가 있어요.");
        });
        assertThat(answered.answer()).isPresent();
        assertThat(appendedBy).containsExactly("schedule");
    }
}
