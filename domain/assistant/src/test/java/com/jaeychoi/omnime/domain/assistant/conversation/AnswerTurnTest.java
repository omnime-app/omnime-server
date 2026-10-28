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

    private final UUID visibleTeam = UUID.randomUUID();

    private AnswerTurn turn(TurnRouter router) {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        ToolGate gate = new ToolGate(
                List.of(),
                new InMemoryConversationRefs(),
                (p, k, id) -> id.equals(visibleTeam),
                entry -> {},
                new com.fasterxml.jackson.databind.ObjectMapper());
        return new AnswerTurn(
                new OpenConversation(store, clock, Duration.ofHours(1), 6000, new ToolResultCompaction(300)),
                store,
                new AgentRunner(model, gate, (key, context) -> "prompt " + key, AgentProgress.NONE),
                AgentCatalog.of(guide, schedule),
                clock,
                router,
                gate);
    }

    /** 사람이 고른 것은 보이는 것만 참조가 되어 그 자리 뒤에 붙는다 — 남의 모임은 흔적도 없다. 앞문도 붙인 글을 본다. */
    @Test
    void picksTheUserCanSeeBecomeRefsInPlace() {
        com.jaeychoi.omnime.domain.assistant.ref.EntityKind team =
                new com.jaeychoi.omnime.domain.assistant.ref.EntityKind("team", "t");
        java.util.concurrent.atomic.AtomicReference<String> routed =
                new java.util.concurrent.atomic.AtomicReference<>();
        String said = "@러닝크루 @남의모임 토요일 러닝";

        turn((principal, key, history, text) -> {
                    routed.set(text);
                    return TurnRouter.Route.answered(key, "아래 카드에서 확인해 주세요.", "fixed");
                })
                .answer(
                        AgentPrincipal.of(user, AgentChannel.APP),
                        SEOUL,
                        "guide",
                        said,
                        List.of(
                                new Picked(team, visibleTeam, 0, 5, Optional.empty()),
                                new Picked(team, UUID.randomUUID(), 6, 5, Optional.empty())),
                        List.of(),
                        Optional.empty(),
                        Optional.empty());

        assertThat(routed.get()).isEqualTo("@러닝크루[t1] @남의모임 토요일 러닝");
        assertThat(stored).extracting(AgentMessage::text).contains("@러닝크루[t1] @남의모임 토요일 러닝");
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

    /** 앞문은 사진을 못 본다 — 사진이 붙은 턴은 앞문을 건너뛰고 맡긴 에이전트가 사진과 함께 받는다. */
    @Test
    void aTurnWithPhotosSkipsTheFrontDoor() {
        model.then(AgentModelReply.answer("포스터의 마라톤을 제안했어요."));

        AnswerTurn.Turn answered = turn((principal, key, history, text) -> {
                    throw new AssertionError("the front door cannot see photos");
                })
                .answer(
                        AgentPrincipal.of(user, AgentChannel.APP),
                        SEOUL,
                        "guide",
                        "이거 봐\n(photos attached: 1)",
                        List.of(),
                        List.of(java.net.URI.create("data:image/png;base64,AAAA")),
                        Optional.empty(),
                        Optional.empty());

        assertThat(answered.route()).isEqualTo("photos");
        assertThat(model.requests()).singleElement().satisfies(request -> assertThat(request.agentKey())
                .isEqualTo("guide"));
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

    /** 분석·메신저는 실행마다 따로다 — 같은 날의 앞 분석(다른 일정)이나 다른 방의 묶음이 실리지 않는다. */
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(
            value = AgentChannel.class,
            names = {"ANALYSIS", "MESSENGER"})
    void runsOutsideTheAppConversationCarryNoEarlierLines(AgentChannel channel) {
        model.then(AgentModelReply.answer("제안할 만한 게 없어요."));

        turn((principal, key, history, text) -> TurnRouter.Route.to(key, "not-routed"))
                .answer(
                        channel == AgentChannel.MESSENGER
                                ? AgentPrincipal.messenger(user, UUID.randomUUID())
                                : AgentPrincipal.of(user, channel),
                        SEOUL,
                        "schedule",
                        "ITEM 고객사 미팅",
                        Optional.empty(),
                        Optional.empty());

        assertThat(model.requests()).singleElement().satisfies(request -> assertThat(request.messages())
                .extracting(AgentMessage::text)
                .doesNotContain("목요일에 뭐 있어?", "치과가 있어요."));
    }
}
