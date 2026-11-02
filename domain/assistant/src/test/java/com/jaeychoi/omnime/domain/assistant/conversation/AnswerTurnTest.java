package com.jaeychoi.omnime.domain.assistant.conversation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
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
import com.jaeychoi.omnime.domain.assistant.AgentUsage;
import com.jaeychoi.omnime.domain.assistant.InMemoryConversationRefs;
import com.jaeychoi.omnime.domain.assistant.ScriptedAgentModel;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCallOutcome;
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
    private final List<AgentTurnRecord> recorded = new ArrayList<>();

    private AnswerTurn turn(TurnRouter router) {
        return turn(router, recorded::add);
    }

    private AnswerTurn turn(TurnRouter router, AgentTurnLog turns) {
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
                gate,
                turns);
    }

    /** 사람이 고른 것은 보이는 것만 참조가 되어 그 자리 뒤에 붙는다 — 남의 모임은 흔적도 없다. 앞문도 붙인 글을 본다. */
    @Test
    void picksTheUserCanSeeBecomeRefsInPlace() {
        com.jaeychoi.omnime.domain.assistant.ref.EntityKind team =
                new com.jaeychoi.omnime.domain.assistant.ref.EntityKind("team", "t");
        java.util.concurrent.atomic.AtomicReference<String> routed =
                new java.util.concurrent.atomic.AtomicReference<>();
        String said = "@러닝크루 @남의모임 토요일 러닝";

        turn((principal, conversationId, key, history, text) -> {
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
        AnswerTurn.Turn answered = turn((principal, conversationId, key, history, text) ->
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

        AnswerTurn.Turn answered = turn((principal, conversationId, key, history, text) -> {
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

        AnswerTurn.Turn answered = turn((principal, conversationId, key, history, text) ->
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

        turn((principal, conversationId, key, history, text) -> TurnRouter.Route.to(key, "not-routed"))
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

    private AnswerTurn.Turn say(TurnRouter router, String text) {
        return turn(router)
                .answer(
                        AgentPrincipal.of(user, AgentChannel.APP),
                        SEOUL,
                        "guide",
                        text,
                        Optional.empty(),
                        Optional.of(UUID.fromString("00000000-0000-0000-0000-00000000000a")));
    }

    private static AgentModelReply costing(AgentModelReply reply, String cost) {
        return new AgentModelReply(
                reply.text(), reply.toolCalls(), "m", new AgentUsage(10, 5, 0, true, new BigDecimal(cost)));
    }

    /** 턴마다 기록 한 줄 — 맡은 에이전트·앞문의 까닭·모델 부르기 수와 비용의 합·도구 호출과 거절. 모델에게 간 부르기는 그 턴 id를 단다. */
    @Test
    void eachTurnLeavesOneRecordWithWhatItUsed() {
        model.then(costing(
                        AgentModelReply.calls(new ToolCall(
                                "c1",
                                "no_such_tool",
                                com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode())),
                        "0.001"))
                .then(costing(AgentModelReply.answer("바꾸는 제안을 만들었어요."), "0.002"));

        say(
                (principal, conversationId, key, history, text) -> TurnRouter.Route.to("schedule", "schedule-direct"),
                "그거 30분 미루자");

        assertThat(recorded).singleElement().satisfies(turn -> {
            assertThat(turn.agentKey()).isEqualTo("schedule");
            assertThat(turn.routeReason()).isEqualTo("schedule-direct");
            assertThat(turn.channel()).isEqualTo(AgentChannel.APP);
            assertThat(turn.userId()).isEqualTo(user);
            assertThat(turn.requestId()).contains(UUID.fromString("00000000-0000-0000-0000-00000000000a"));
            assertThat(turn.startedAt()).isEqualTo(NOW);
            assertThat(turn.modelCalls()).isEqualTo(2);
            assertThat(turn.cost()).isEqualByComparingTo("0.003");
            assertThat(turn.costKnown()).isTrue();
            assertThat(turn.toolCallCount()).isEqualTo(1);
            assertThat(turn.toolRefusals()).isEqualTo(1);
            assertThat(turn.toolCalls()).singleElement().satisfies(call -> {
                assertThat(call.agentKey()).isEqualTo("schedule");
                assertThat(call.tool()).isEqualTo("no_such_tool");
                assertThat(call.outcome()).isEqualTo(ToolCallOutcome.UNKNOWN_TOOL);
            });
            assertThat(turn.outcome()).isEqualTo(AgentTurnRecord.Outcome.ANSWERED);
            assertThat(model.requests()).extracting(request -> request.turnId()).containsOnly(turn.turnId());
        });
    }

    /** 제공자가 비용을 한 번이라도 알려 주지 않으면 비용을 안다고 적지 않는다 — 아는 것만 더한 값과 섞이지 않게. */
    @Test
    void anUnreportedCostIsNotCountedAsKnown() {
        model.then(costing(
                        AgentModelReply.calls(new ToolCall(
                                "c1",
                                "no_such_tool",
                                com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode())),
                        "0.001"))
                .then(AgentModelReply.answer("치과가 있어요."));

        say((principal, conversationId, key, history, text) -> TurnRouter.Route.to("guide", "guide"), "목요일 뭐 있어?");

        assertThat(recorded).singleElement().satisfies(turn -> {
            assertThat(turn.modelCalls()).isEqualTo(2);
            assertThat(turn.cost()).isEqualByComparingTo("0.001");
            assertThat(turn.costKnown()).isFalse();
        });
    }

    @Test
    void aFixedAnswerIsRecordedWithoutModelCalls() {
        say(
                (principal, conversationId, key, history, text) ->
                        TurnRouter.Route.answered(key, "일정에 관한 일을 도와드릴 수 있어요.", "fixed"),
                "점심 뭐 먹지");

        assertThat(recorded).singleElement().satisfies(turn -> {
            assertThat(turn.agentKey()).isEqualTo("guide");
            assertThat(turn.routeReason()).isEqualTo("fixed");
            assertThat(turn.modelCalls()).isZero();
            assertThat(turn.outcome()).isEqualTo(AgentTurnRecord.Outcome.ANSWERED);
        });
    }

    /** 실패한 턴도 남는다 — 맡은 에이전트 몫으로. 실패는 그대로 부른 쪽에 간다. */
    @Test
    void aFailedTurnIsRecordedAndStillFails() {
        model.then(request -> {
            throw new IllegalStateException("provider down");
        });

        assertThatThrownBy(() -> say(
                        (principal, conversationId, key, history, text) ->
                                TurnRouter.Route.to("schedule", "schedule-direct"),
                        "그거 미루자"))
                .isInstanceOf(IllegalStateException.class);

        assertThat(recorded).singleElement().satisfies(turn -> {
            assertThat(turn.agentKey()).isEqualTo("schedule");
            assertThat(turn.outcome()).isEqualTo(AgentTurnRecord.Outcome.FAILED);
        });
    }

    /** 기록은 턴의 일이 아니다 — 남기지 못해도 답은 나간다. */
    @Test
    void aBrokenLogDoesNotBreakTheTurn() {
        model.then(AgentModelReply.answer("치과가 있어요."));

        AnswerTurn.Turn answered = turn(
                        (principal, conversationId, key, history, text) -> TurnRouter.Route.to("guide", "guide"),
                        turn -> {
                            throw new IllegalStateException("db down");
                        })
                .answer(
                        AgentPrincipal.of(user, AgentChannel.APP),
                        SEOUL,
                        "guide",
                        "목요일 뭐 있어?",
                        Optional.empty(),
                        Optional.empty());

        assertThat(answered.answer()).contains("치과가 있어요.");
    }
}
