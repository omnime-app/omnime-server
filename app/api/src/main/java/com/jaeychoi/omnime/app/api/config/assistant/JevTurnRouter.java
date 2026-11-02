package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.AgentDefinition;
import com.jaeychoi.omnime.domain.assistant.AgentMessage;
import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;
import com.jaeychoi.omnime.domain.assistant.conversation.TurnRouter;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.Decision;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionQuestion;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionRequest;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptSource;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiCaller;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * AI 대화의 앞문 — 판정 모델(지금은 Jev)이 이 턴을 누가 맡을지 고른다. 출력이 없어 한 번에 약 0.045원이다.
 *
 * <ul>
 *   <li>한 건 만들기·바꾸기, 확신 높음 → 일정 에이전트가 바로(안내 한 겹을 건너뜀)
 *   <li>모임 일, 확신 높음 → 모임 에이전트가 바로
 *   <li>근무표·교대·근무 신청·근무 바꾸기(보기 포함), 확신 높음 → 근무 에이전트가 바로(2026-10-30). 근무 보기 질문도 여기다 — 안내에는 근무
 *       읽기 도구가 없다
 *   <li>설정 보기·바꾸기, 확신 높음 → 일정 에이전트가 바로(설정 카드와 일정 하나의 알림 바꾸기를 함께 들고 "알림 꺼 줘"를 가른다).
 *       "모임 알림"도 모임 일이 아니라 설정이다
 *   <li>보기 질문, 확신 높음 → 읽기 도구만 쓰는 안내(도구 정의가 짧아짐)
 *   <li>일정과 무관한 말, 확신 높음 → 정해 둔 한 줄(모델 0회)
 *   <li>여러 일이 섞임, 확신 낮음, 판정 실패 → 안내(전체 도구)
 * </ul>
 *
 * <p>실측(10-27, 18문항×3): gpt-6-luna 요청 하나 0.58 → 0.38원, 54/54 그대로. 판정이 늦거나 실패해도 안내로 가면 그만이라 짧은
 * 시간 제한을 그대로 쓴다. 바꾸는 쪽은 언제나 확신이 높을 때만이다 — 틀리면 정확도를 깎는 쪽이라서.
 *
 * <p><b>근무표 일이 있는 사람</b>(코드가 센다, {@link RosterWork})의 근무 아닌 바로 가기는 더 확신할 때만이다({@value #CONFIDENT_WITH_ROSTER}) —
 * "신청 마감해 줘"·"다 승인해 줘"·"14일도 안 돼"처럼 맥락 없는 짧은 말이 모임·일정·잡담으로 확신 있게 갔다(실측 10-31, 11건). 애매하면 안내가 받고,
 * 안내는 지시문 끝의 근무 맥락 줄을 보고 {@code ask_roster}로 맡긴다. 맥락만으로 근무로 바로 보내지는 않는다 — 근무 바로 가기는 판정이 근무라고 할
 * 때뿐이다. 일정을 집어 온 말(#치과[s2])의 바꾸기·만들기와 설정은 그대로다. 근무표 일에 쓰는 말({@link #ROSTER_WORDS} — 신청·마감·요청·"온 거")이
 * 들었으면 확신이 높아도 안내가 받는다.
 *
 * <p><b>앞 카드를 고쳐 말하면 그 카드를 만든 에이전트가 받는다</b>({@link #cardMaker}, 판정 전에 코드가 본다) — "아니 러닝클럽으로"가 판정으로
 * 일정 에이전트에 가서 모임 카드를 고치지 못하고 되물었다(실측 10-31). 고쳐 말하는 말({@link #CORRECTION})이고 최근 몇 턴에 기다리는 카드가
 * 있을 때만이다. 받은 에이전트는 앞 대화에서 그 카드의 참조를 본다.
 *
 * <p><b>열린 근무표 만들기 세션은 카드보다 앞선다</b>({@link RosterSession}, 2026-11-02) — 세션 뒤에 딴 일("내일 3시 미용실")로 카드가 서고
 * "아까 근무표 이어서 할게, A 규칙으로"라고 하면 "아까"가 고쳐 말하기로 읽혀 미용실 카드를 만든 일정 에이전트가 받았다(실측 11-02, 2/2). 세션은
 * 카드가 아니라 대화 초안이라 {@link #cardMaker}에 보이지 않는다. 고쳐 말하거나 이어 가는 말({@link #CONTINUATION})에 근무 말이 들었고 이
 * 대화에 세션이 열려 있으면 근무 에이전트가 받는다. 세션이 없어도 근무 말이면 근무 아닌 카드의 주인에게 보내지 않고 판정에 맡긴다.
 *
 * <p><b>내 모임 이름 + 모임 관리 말이면 모임 일이다</b>({@link #GROUP_MATTERS}, 2026-11-02) — "러닝크루 이름 러닝으로 바꿔 줘"를 판정이 일정
 * 바꾸기(이름 바꾸기)로 확신해 일정 에이전트가 일정을 찾다 끝났다(실측 11-02, 2/2). 판정은 "러닝크루"가 모임인 줄 모른다 — 코드는 안다
 * ({@link GroupNames}). 판정이 만들기·바꾸기일 때만 모임 에이전트로 돌린다. 모임 관리 말이 없으면("러닝크루 회식 7시로") 판정대로다.
 */
@Slf4j
@RequiredArgsConstructor
public final class JevTurnRouter implements TurnRouter {
    static final double CONFIDENT = 0.8;
    /** 근무표 일이 있는 사람의 근무 아닌 바로 가기 문턱. */
    static final double CONFIDENT_WITH_ROSTER = 0.9;

    static final double MIXED = 0.5;
    /** 근무 맥락이 있으면 문턱이 오르는 판정 — 근무 말을 잘못 받을 수 있는 쪽. */
    private static final Set<String> ROSTER_LOOKALIKES = Set.of("GROUP", "NONE", "VIEW", "MODIFY", "CREATE");
    /**
     * 근무표 일에 쓰는 말 — 근무표 일이 있는 사람이 이런 말을 하면 판정이 근무가 아니라고 확신해도 안내가 받는다(실측 10-31 두 번째: "신청 마감 이틀
     * 늘려 줘"가 일정으로, "내 요청 취소해 줘"가 일정으로, "나한테 온 거 있어?"가 모임 초대만 보는 읽기 안내로 갔다). 안내는 끝의 근무 맥락 줄을 보고
     * 근무로 맡기거나 일정으로 맡긴다 — 근무로 바로 보내지는 않는다.
     */
    private static final Pattern ROSTER_WORDS = Pattern.compile("근무|교대|대타|신청|마감|승인|요청|물어본|휴무|온\\s*거|온\\s*것|들어온");

    /**
     * 근무를 때로만 쓰는 말 — "토요일 근무 끝나고 7시 영화"는 근무 일이 아니라 새 일정이다. 근무 말이 들었어도 판정이 만들기면 일정 에이전트가
     * 받는다(실측 10-31: 안내를 거쳐 근무 에이전트로 가서 아무것도 만들지 못했다).
     */
    private static final Pattern AFTER_WORK =
            Pattern.compile("(근무|교대|알바|출근|퇴근)\\s*(끝나고|마치고|끝난\\s*(뒤|후|다음)|후에?|다음에|전에|가기\\s*전)|퇴근\\s*(하고|길)");

    /** 앞에서 한 것을 고쳐 말하는 말 — "아니 러닝클럽으로", "말고 4시", "아까 미용실 5시로". */
    private static final Pattern CORRECTION = Pattern.compile("^\\s*(아니|아냐|아뇨|말고|그거\\s*말고|그게\\s*아니라|정정)|아까|방금");
    /** 앞에서 하던 일을 이어 가는 말 — "근무표 이어서 할게", "계속하자". */
    private static final Pattern CONTINUATION = Pattern.compile("이어서|이어\\s*(가|하|할)|계속\\s*(하|할|해|진행)|다시\\s*(하|할|해)");
    /** 근무표 만들기 세션에 쓰는 말 — 근무 말에 세션의 근무 규칙을 더한다. */
    private static final Pattern ROSTER_SESSION_WORDS = Pattern.compile("근무|교대|규칙");
    /** 모임 자체를 고치는 말 — 내 모임 이름과 함께 오면 모임 일이다. */
    private static final Pattern GROUP_MATTERS = Pattern.compile("이름|소개|설명|색깔|색상|멤버|초대|모임장|정원|인원|가입|내보내|탈퇴|나가");
    /** 이보다 짧은 모임 이름은 말 속에서 찾지 않는다 — 한 글자 이름은 아무 말에나 든다. */
    private static final int MIN_GROUP_NAME = 2;
    /** 기다리는 카드를 찾아 거슬러 보는 사람 말의 수. */
    private static final int CARD_TURNS_BACK = 3;
    /** 카드를 만드는 에이전트 — 고쳐 말하면 만든 쪽이 받는다. */
    private static final List<AgentDefinition> CARD_AGENTS =
            List.of(AssistantAgents.SCHEDULE, AssistantAgents.TEAM, AssistantAgents.ROSTER);

    /**
     * 앞 대화를 가리키는 말 — 이러면 판정 없이 잇는다(정해진 규칙은 코드로). "그거 4시로", "아까 사진에서", "그중 소풍만", "해님반 것도",
     * "그건 빼 줘". 기획 omni-multiturn-context(2026-11-02) 4-1.
     */
    private static final Pattern REFERS_BACK =
            Pattern.compile("그거|그건|그걸|그것|그게|이거|이건|이걸|아까|방금|위에|위의|그중|그\\s*중|그\\s*사진|사진에서|사진\\s*속|앞에서|앞\\s*사진"
                    + "|마저|나머지|그\\s*일정|그\\s*카드|것도|거도|것만|거만|빼\\s*줘|빼줘|빼고|다시\\s*보낼");
    /** 짧은 대답 — Omni가 물은 것에 답하는 말("응", "3시야", "오후 4시로"). 판정 없이 잇는다. */
    private static final Pattern SHORT_ANSWER = Pattern.compile(
            "^\\s*(응|어|네|넵|넹|예|ㅇㅇ|ㅇㅋ|좋아|좋아요|그래|그래요|아니|아니요|아뇨|맞아|맞아요|오케이|ok|OK)[\\s.!~요]*$"
                    + "|^\\s*(오전|오후|저녁|아침|낮|밤)?\\s*\\d{1,2}\\s*시(\\s*\\d{1,2}\\s*분|\\s*반)?\\s*(이야|야|요|이요|예요|로|으로|에|부터)?[\\s.!]*$");
    /**
     * 앞 대화를 끊는 문턱 — 판정의 "잇는다" 확률이 이보다 낮을 때만 앞 줄을 싣지 않는다. 잘못 끊으면 "그거"를 못 찾아 바로 틀리고, 잘못 이으면
     * 시각 표시가 있어 맡은 에이전트가 한 번 더 거를 수 있어서 끊는 쪽을 보수적으로 둔다. 값은 실측으로 정한다(Q5, 2026-11-02 사용자).
     */
    public static final double CUT_BELOW = 0.3;
    /** 앞문에 싣는 앞 턴 사람 말 수. */
    private static final int EARLIER_TURNS = 3;
    /** 앞문에 싣는 마지막 Omni 답의 글자 수 — "3시야"가 Omni의 "몇 시예요?"에 대한 답인지 알게. */
    private static final int LAST_REPLY_CHARS = 120;

    /** 사람이 앱에서 일정·제안·메모를 집어 온 자리(#치과[s2]) — 바꾸기·만들기의 대상이 분명하다. */
    private static final Pattern PICKED_ITEM = Pattern.compile("\\[[spmd]\\d+[\\],]");

    /** 이 사람에게 지금 근무표 일이 있는가 — 코드가 센다({@code RosterTurnContext}). */
    @FunctionalInterface
    public interface RosterWork {
        boolean active(UUID userId);

        RosterWork NONE = userId -> false;
    }
    /** 이 대화에 이 사람의 근무표 만들기 세션이 열려 있는가 — 코드가 본다({@code RosterSessions}). */
    @FunctionalInterface
    public interface RosterSession {
        boolean open(UUID conversationId, UUID userId);

        RosterSession NONE = (conversationId, userId) -> false;
    }

    /** 이 사람이 든 모임의 이름 — 코드가 센다. 모델에게 가지 않고 말과 견주기만 한다. */
    @FunctionalInterface
    public interface GroupNames {
        List<String> of(UUID userId);

        GroupNames NONE = userId -> List.of();
    }

    /**
     * 일정과 무관한 말에 모델 없이 하는 답. 할 수 있는 일만 말한다(화면 문구 규칙). "이거 어떻게 써?" 같은 앱 질문도 여기로 오므로
     * 하는 일을 짧고 넓게 말한다 — 기능을 늘어놓지 않는다.
     */
    static final String OFF_TOPIC = "저는 Omni예요. 개인·모임 일정부터 앱 설정까지, 하고 싶은 일을 편하게 말해 주세요.";

    private final DecisionGateway decisions;
    private final PromptSource prompts;
    private final RosterWork rosterWork;
    private final RosterSession rosterSession;
    private final GroupNames groupNames;
    private volatile double cutBelow = CUT_BELOW;

    /** 앞 대화를 끊는 문턱을 바꾼다(설정 {@code ai.conversation.cut-below}). */
    public JevTurnRouter cutBelow(double value) {
        if (value < 0 || value > 1) {
            throw new IllegalArgumentException("cut-below must be 0..1");
        }
        this.cutBelow = value;
        return this;
    }

    public JevTurnRouter(DecisionGateway decisions, PromptSource prompts) {
        this(decisions, prompts, RosterWork.NONE);
    }

    public JevTurnRouter(DecisionGateway decisions, PromptSource prompts, RosterWork rosterWork) {
        this(decisions, prompts, rosterWork, RosterSession.NONE, GroupNames.NONE);
    }

    @Override
    public Route route(
            AgentPrincipal principal,
            UUID conversationId,
            String defaultAgentKey,
            List<AgentMessage> history,
            String text) {
        Continuity continuity = new Continuity(history, text);
        Route chosen = choose(principal, conversationId, defaultAgentKey, history, text, continuity);
        return continuity.cut(cutBelow) ? chosen.newTopic() : chosen;
    }

    /** 사진 턴 — 길은 안내 그대로, 잇는지만 판정한다(앞문 한 번, 질문 하나). */
    @Override
    public Route photos(
            AgentPrincipal principal,
            UUID conversationId,
            String defaultAgentKey,
            List<AgentMessage> history,
            String text) {
        Route route = Route.to(defaultAgentKey, "photos");
        Continuity continuity = new Continuity(history, text);
        if (principal.channel() != AgentChannel.APP || !continuity.ask()) {
            return route;
        }
        try {
            Decision decision = decisions.decide(new DecisionRequest(
                    stateOf(history, text),
                    Map.of("continues", continuesQuestion()),
                    java.util.Optional.of(
                            new AiCaller(principal.userId(), prompts.current().version("agent-continues"), false))));
            continuity.read(decision);
        } catch (RuntimeException failed) {
            log.warn("continuity check skipped, the earlier talk goes along: {}", failed.toString());
        }
        return continuity.cut(cutBelow) ? route.newTopic() : route;
    }

    private DecisionQuestion.YesNo continuesQuestion() {
        return new DecisionQuestion.YesNo(
                prompts.current().text("agent-continues").strip());
    }

    /**
     * 이 말이 앞 대화를 잇는가. 앞 줄이 없거나, 앞을 가리키는 말·짧은 대답이면 판정 없이 잇는다. 아니면 판정의 "잇는다" 확률을 보고, 판정이
     * 없거나 실패하면 잇는다(지금 동작).
     */
    private static final class Continuity {
        private final boolean ask;
        private Double yes;

        Continuity(List<AgentMessage> history, String text) {
            boolean earlierWords = history.stream().anyMatch(message -> message.role() == AgentMessage.Role.USER);
            this.ask = earlierWords
                    && !REFERS_BACK.matcher(text).find()
                    && !SHORT_ANSWER.matcher(text).find()
                    && !CORRECTION.matcher(text).find()
                    && !CONTINUATION.matcher(text).find();
        }

        boolean ask() {
            return ask;
        }

        void read(Decision decision) {
            decision.answer("continues").map(Decision.Answer::yes).ifPresent(value -> yes = value);
        }

        boolean cut(double below) {
            return ask && yes != null && yes < below;
        }
    }

    private Route choose(
            AgentPrincipal principal,
            UUID conversationId,
            String defaultAgentKey,
            List<AgentMessage> history,
            String text,
            Continuity continuity) {
        if (principal.channel() != AgentChannel.APP
                || !AssistantAgents.GUIDE.key().equals(defaultAgentKey)) {
            return Route.to(defaultAgentKey, "not-routed");
        }
        boolean correction = CORRECTION.matcher(text).find();
        boolean rosterTalk = ROSTER_SESSION_WORDS.matcher(text).find()
                && !AFTER_WORK.matcher(text).find();
        if ((correction || CONTINUATION.matcher(text).find())
                && rosterTalk
                && rosterSession.open(conversationId, principal.userId())) {
            return Route.to(AssistantAgents.ROSTER.key(), "roster-session");
        }
        if (correction) {
            Optional<String> maker =
                    cardMaker(history).filter(agent -> !rosterTalk || agent.equals(AssistantAgents.ROSTER.key()));
            if (maker.isPresent()) {
                return Route.to(maker.get(), "card-correction");
            }
        }
        Decision decision;
        try {
            Map<String, DecisionQuestion> questions = new java.util.LinkedHashMap<>();
            questions.put(
                    "action", DecisionQuestion.Choice.parse(prompts.current().text("agent-route")));
            questions.put(
                    "mixed",
                    new DecisionQuestion.YesNo(
                            prompts.current().text("agent-mixed").strip()));
            if (continuity.ask()) {
                // 잇는지도 같은 판정 한 번에 묻는다 — 모델을 한 번 더 부르지 않는다.
                questions.put("continues", continuesQuestion());
            }
            decision = decisions.decide(new DecisionRequest(
                    stateOf(history, text),
                    questions,
                    java.util.Optional.of(
                            new AiCaller(principal.userId(), prompts.current().version("agent-route"), false))));
            continuity.read(decision);
        } catch (RuntimeException failed) {
            log.warn("agent front door skipped, the guide takes the turn: {}", failed.toString());
            return Route.to(defaultAgentKey, "front-door-failed");
        }
        Decision.Answer action = decision.answer("action").orElse(null);
        double mixed = decision.answer("mixed")
                .map(answer -> answer.yes() == null ? 1.0 : answer.yes())
                .orElse(1.0);
        if (action == null || action.confidence() < CONFIDENT || mixed >= MIXED) {
            return Route.to(defaultAgentKey, "guide");
        }
        boolean pickedScheduleWork = isScheduleWork(action.choice())
                && (PICKED_ITEM.matcher(text).find()
                        || action.choice().equals("CREATE")
                                && AFTER_WORK.matcher(text).find());
        if (ROSTER_LOOKALIKES.contains(action.choice()) && !pickedScheduleWork) {
            boolean lowForRoster = action.confidence() < CONFIDENT_WITH_ROSTER;
            boolean rosterWords = ROSTER_WORDS.matcher(text).find();
            if ((lowForRoster || rosterWords) && rosterWork.active(principal.userId())) {
                return Route.to(defaultAgentKey, "guide-roster-context");
            }
        }
        if (isScheduleWork(action.choice())
                && !PICKED_ITEM.matcher(text).find()
                && GROUP_MATTERS.matcher(text).find()
                && namesMyGroup(principal, text)) {
            return Route.to(AssistantAgents.TEAM.key(), "team-named");
        }
        return switch (action.choice()) {
            case "CREATE", "MODIFY" -> Route.to(AssistantAgents.SCHEDULE.key(), "schedule-direct");
            case "GROUP" -> Route.to(AssistantAgents.TEAM.key(), "team-direct");
            case "ROSTER" -> Route.to(AssistantAgents.ROSTER.key(), "roster-direct");
            case "SETTINGS" -> Route.to(AssistantAgents.SCHEDULE.key(), "settings-direct");
            case "VIEW" -> Route.to(AssistantAgents.GUIDE_READ_ONLY.key(), "guide-read-only");
            case "NONE" -> Route.answered(defaultAgentKey, OFF_TOPIC, "fixed");
            default -> Route.to(defaultAgentKey, "guide");
        };
    }

    /**
     * 최근 {@value #CARD_TURNS_BACK}턴 안에서 마지막으로 기다리는 카드를 낸 에이전트. 맡긴 턴이면 맡기기 도구({@code ask_team})로, 바로 맡은 턴이면
     * 카드 도구를 가진 에이전트가 하나뿐일 때 그 에이전트로 안다. 기다리는지는 도구 결과의 칸({@code waiting_for}·{@code waiting_because})으로
     * 본다 — 그사이 앱에서 정했을 수 있지만, 그러면 받은 에이전트의 도구가 정해졌다고 알린다.
     */
    static Optional<String> cardMaker(List<AgentMessage> history) {
        Map<String, String> calls = new HashMap<>();
        history.forEach(message -> message.toolCalls().forEach(call -> calls.put(call.id(), call.name())));
        int users = 0;
        for (int i = history.size() - 1; i >= 0 && users < CARD_TURNS_BACK; i--) {
            AgentMessage message = history.get(i);
            if (message.role() == AgentMessage.Role.USER) {
                users++;
                continue;
            }
            if (message.role() != AgentMessage.Role.TOOL
                    || !(message.text().contains("waiting_for")
                            || message.text().contains("waiting_because"))) {
                continue;
            }
            Optional<String> maker = message.toolCallId().map(calls::get).flatMap(JevTurnRouter::agentOfTool);
            if (maker.isPresent()) {
                return maker;
            }
        }
        return Optional.empty();
    }

    private static Optional<String> agentOfTool(String toolName) {
        if (toolName.startsWith("ask_")) {
            String key = toolName.substring("ask_".length());
            return CARD_AGENTS.stream()
                    .map(AgentDefinition::key)
                    .filter(key::equals)
                    .findFirst();
        }
        List<String> having = CARD_AGENTS.stream()
                .filter(agent -> agent.allows(toolName))
                .map(AgentDefinition::key)
                .toList();
        return having.size() == 1 ? Optional.of(having.getFirst()) : Optional.empty();
    }

    /** 말에 이 사람의 모임 이름이 낱말로 들었는가 — 앞이 말의 처음·빈칸·기호다("@러닝크루", "러닝크루 이름"). 뒤의 조사는 그대로 둔다. */
    private boolean namesMyGroup(AgentPrincipal principal, String text) {
        for (String name : groupNames.of(principal.userId())) {
            String trimmed = name == null ? "" : name.strip();
            if (trimmed.length() < MIN_GROUP_NAME) {
                continue;
            }
            for (int at = text.indexOf(trimmed); at >= 0; at = text.indexOf(trimmed, at + 1)) {
                if (at == 0 || !Character.isLetterOrDigit(text.charAt(at - 1))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isScheduleWork(String choice) {
        return choice.equals("MODIFY") || choice.equals("CREATE");
    }

    /**
     * 앞 턴의 사람 말 최근 {@value #EARLIER_TURNS}개와 마지막 Omni 답 앞머리 — "그거 30분 미루자"가 바꾸기인지, "3시야"가 Omni의 물음에
     * 대한 답인지 알려면 필요하다. 사람 말 앞에는 얼마나 전 말인지가 붙어 온다({@code OpenConversation}). 도구 결과는 싣지 않는다(일정 내용).
     */
    static String stateOf(List<AgentMessage> history, String text) {
        List<String> said = history.stream()
                .filter(message -> message.role() == AgentMessage.Role.USER)
                .map(AgentMessage::text)
                .toList();
        String earlier = String.join(" / ", said.subList(Math.max(0, said.size() - EARLIER_TURNS), said.size()));
        String reply = "";
        for (int i = history.size() - 1; i >= 0; i--) {
            AgentMessage message = history.get(i);
            if (message.role() == AgentMessage.Role.ASSISTANT && !message.text().isBlank()) {
                String line = message.text().replace('\n', ' ').strip();
                reply = line.length() > LAST_REPLY_CHARS ? line.substring(0, LAST_REPLY_CHARS) + "…" : line;
                break;
            }
        }
        return (earlier.isBlank() ? "" : "EARLIER: " + earlier + "\n")
                + (reply.isBlank() ? "" : "LAST REPLY: " + reply + "\n")
                + "INPUT: " + text;
    }
}
