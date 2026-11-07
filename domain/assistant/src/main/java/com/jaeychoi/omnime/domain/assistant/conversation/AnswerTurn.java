package com.jaeychoi.omnime.domain.assistant.conversation;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Comparator;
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
import com.jaeychoi.omnime.domain.assistant.tool.ToolGate;
import com.jaeychoi.omnime.domain.assistant.tool.TurnContinuation;
import com.jaeychoi.omnime.domain.assistant.tool.TurnDevice;
import com.jaeychoi.omnime.domain.assistant.tool.TurnMeter;
import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 사람의 말 한 턴에 답한다 — 이어 갈 대화를 열고, 앞 줄을 실어 에이전트를 돌리고, 이번 턴의 줄을 남긴다.
 *
 * <p>신원은 부르는 쪽이 이미 확인한 것({@link AgentPrincipal})만 받는다. 대화도 참조도 그 사람 것만 열린다.
 *
 * <p>사람이 앱에서 고른 것({@link Picked})은 보이는 것만 참조로 바꿔 말의 그 자리 뒤에 붙인다. 앞문과 에이전트 모두 붙인 글을 본다.
 *
 * <p>누가 맡을지는 앞문({@link TurnRouter})이 먼저 고른다. 바로 맡은 전문 에이전트도 같은 대화의 앞 줄을 받는다 — 이 턴의 주인이라서.
 *
 * <p>턴마다 운영 기록 한 줄({@link AgentTurnLog})을 남긴다 — 실패로 끝난 턴도. 앞문 판정의 비용은 여기 들지 않는다(앞문 지시문의 사용량
 * 줄로 따로 보인다).
 */
public final class AnswerTurn {
    private final OpenConversation conversations;
    private final ConversationStore store;
    private final AgentRunner runner;
    private final AgentCatalog agents;
    private final Clock clock;
    private final TurnRouter router;
    private final ToolGate gate;
    private final AgentTurnLog turns;

    public AnswerTurn(
            OpenConversation conversations,
            ConversationStore store,
            AgentRunner runner,
            AgentCatalog agents,
            Clock clock,
            TurnRouter router,
            ToolGate gate) {
        this(conversations, store, runner, agents, clock, router, gate, AgentTurnLog.NONE);
    }

    public AnswerTurn(
            OpenConversation conversations,
            ConversationStore store,
            AgentRunner runner,
            AgentCatalog agents,
            Clock clock,
            TurnRouter router,
            ToolGate gate,
            AgentTurnLog turns) {
        this.conversations = conversations;
        this.store = store;
        this.runner = runner;
        this.agents = agents;
        this.clock = clock;
        this.router = router;
        this.gate = gate;
        this.turns = turns;
    }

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
        return answer(principal, zone, agentKey, text, List.of(), List.of(), source, requestId);
    }

    /**
     * @param images 이번 턴에 올린 사진(읽기용 주소). 맡긴 에이전트도 본다. 대화 줄에는 남지 않는다 — 말에 "(사진 N장)"을 적는 것은 부르는
     *     쪽이다
     */
    public Turn answer(
            AgentPrincipal principal,
            ZoneId zone,
            String agentKey,
            String said,
            List<Picked> picked,
            List<URI> images,
            Optional<String> source,
            Optional<UUID> requestId) {
        return answer(principal, zone, agentKey, said, picked, images, Optional.empty(), source, requestId);
    }

    /**
     * @param device 이번 턴에 앱이 실은 기기 문맥. 도구가 읽는다(기기 설정 보기·바꾸기 카드). 대화 줄에는 남지 않는다 — 말과 함께
     *     요청에 남아 있다
     */
    public Turn answer(
            AgentPrincipal principal,
            ZoneId zone,
            String agentKey,
            String said,
            List<Picked> picked,
            List<URI> images,
            Optional<TurnDevice> device,
            Optional<String> source,
            Optional<UUID> requestId) {
        return answer(
                principal,
                zone,
                agentKey,
                said,
                said,
                picked,
                images,
                device,
                source,
                requestId,
                new TurnContinuation());
    }

    /**
     * @param original 사람이 한 말 그대로 — 제안의 원문으로 남는다. {@code said}는 모델에게 줄 글이라 메모 줄·사진 수·이어 찾기 줄·남의 글 포장이
     *     붙을 수 있다. 사람에게 보일 글은 이것이다
     * @param continuation 사진 이어 찾기의 기준 — 들어올 때 찾을 첫 시각을 들고, 끝나면 이번 턴이 어디까지 만들었고 더 있는지를 든다. 부르는 쪽이
     *     만들어 넘기고 턴이 끝난 뒤 읽는다
     */
    public Turn answer(
            AgentPrincipal principal,
            ZoneId zone,
            String agentKey,
            String said,
            String original,
            List<Picked> picked,
            List<URI> images,
            Optional<TurnDevice> device,
            Optional<String> source,
            Optional<UUID> requestId,
            TurnContinuation continuation) {
        Instant started = clock.instant();
        TurnMeter meter = new TurnMeter(UuidV7.generate(started));
        Metered metered = new Metered(agentKey, "");
        try {
            Turn turn = run(
                    principal,
                    zone,
                    agentKey,
                    said,
                    original,
                    picked,
                    images,
                    device,
                    source,
                    requestId,
                    continuation,
                    meter,
                    metered);
            recorded(principal, requestId, started, meter, metered, outcomeOf(turn));
            return turn;
        } catch (RuntimeException failure) {
            recorded(principal, requestId, started, meter, metered, AgentTurnRecord.Outcome.FAILED);
            throw failure;
        }
    }

    /** 앞문이 고른 길 — 턴이 중간에 끝나도 기록이 어느 에이전트 몫인지 알게 고르는 대로 적는다. */
    private static final class Metered {
        private String agentKey;
        private String reason;

        Metered(String agentKey, String reason) {
            this.agentKey = agentKey;
            this.reason = reason;
        }
    }

    private Turn run(
            AgentPrincipal principal,
            ZoneId zone,
            String agentKey,
            String said,
            String original,
            List<Picked> picked,
            List<URI> images,
            Optional<TurnDevice> device,
            Optional<String> source,
            Optional<UUID> requestId,
            TurnContinuation continuation,
            TurnMeter meter,
            Metered metered) {
        OpenConversation.Opened opened = conversations.open(principal.userId(), principal.channel(), zone);
        UUID conversationId = opened.conversation().id();
        String text = marked(ToolContext.root(principal, conversationId, agentKey), said, picked);
        // 앞문은 글만 본다. 사진이 붙은 턴을 글로 가르면 "이거 봐"와 함께 온 포스터를 열어 보지도 않고 "무관한 말"로 닫는다(실측 10-28) —
        // 사진은 언제나 맡긴 에이전트가 직접 본다.
        TurnRouter.Route route = images.isEmpty()
                ? router.route(principal, conversationId, agentKey, opened.history(), text)
                : router.photos(principal, conversationId, agentKey, opened.history(), text);
        // 앞 대화를 잇지 않는 말이면 앞 줄을 싣지 않는다 — 대화와 참조는 그대로라 나중에 "아까 카드"를 가리키면 풀린다.
        List<AgentMessage> history = route.continues() ? opened.history() : List.of();
        metered.agentKey = route.agentKey();
        metered.reason = route.reason();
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
        ToolContext context = ToolContext.root(principal, conversationId, agent.key())
                .forTurn(text, original, source, requestId)
                .withImages(images)
                .withDevice(device)
                .withContinuation(continuation)
                .withMeter(meter);
        AgentOutcome outcome = runner.run(agent, context, history, text);
        store.append(conversationId, principal.userId(), agent.key(), outcome.added(), clock.instant());
        return new Turn(conversationId, outcome.answer(), context.trail().all(), outcome.ending(), route.reason());
    }

    private static AgentTurnRecord.Outcome outcomeOf(Turn turn) {
        return switch (turn.ending()) {
            case TIME_LIMIT -> AgentTurnRecord.Outcome.TIMED_OUT;
            case STEP_LIMIT, TOOL_LIMIT -> turn.produced().isEmpty()
                    ? AgentTurnRecord.Outcome.LIMITED
                    : AgentTurnRecord.Outcome.CARD;
            case ANSWERED -> turn.produced().isEmpty()
                    ? AgentTurnRecord.Outcome.ANSWERED
                    : AgentTurnRecord.Outcome.CARD;
        };
    }

    private void recorded(
            AgentPrincipal principal,
            Optional<UUID> requestId,
            Instant started,
            TurnMeter meter,
            Metered metered,
            AgentTurnRecord.Outcome outcome) {
        TurnMeter.Reading reading = meter.read();
        try {
            turns.record(new AgentTurnRecord(
                    meter.turnId(),
                    requestId,
                    principal.userId(),
                    principal.channel(),
                    metered.agentKey,
                    metered.reason,
                    started,
                    Math.max(0, Duration.between(started, clock.instant()).toMillis()),
                    reading.modelCalls(),
                    reading.cost(),
                    reading.costKnown(),
                    outcome,
                    reading.toolCalls()));
        } catch (RuntimeException ignored) {
            // 기록은 턴의 일이 아니다 — 남기지 못해도 답은 나간다. 채우는 쪽이 이미 로그를 남긴다.
        }
    }

    /** 고른 자리 뒤에 참조를 붙인다. 뒤의 자리부터 붙여 앞의 자리가 밀리지 않게. 글 밖을 가리키는 고름은 버린다. */
    private String marked(ToolContext context, String said, List<Picked> picked) {
        StringBuilder text = new StringBuilder(said);
        picked.stream()
                .filter(pick -> pick.start() + pick.length() <= said.length())
                .sorted(Comparator.comparingInt(Picked::start).reversed())
                .forEach(pick -> gate.introduce(context, pick.kind(), pick.id())
                        .ifPresent(ref -> text.insert(
                                pick.start() + pick.length(),
                                "[" + ref + pick.note().map(note -> ", " + note).orElse("") + "]")));
        return text.toString();
    }
}
