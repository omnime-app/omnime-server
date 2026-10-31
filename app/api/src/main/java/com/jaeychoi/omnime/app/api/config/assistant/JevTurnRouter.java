package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.assistant.AgentChannel;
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

    /** 사람이 앱에서 일정·제안·메모를 집어 온 자리(#치과[s2]) — 바꾸기·만들기의 대상이 분명하다. */
    private static final Pattern PICKED_ITEM = Pattern.compile("\\[[spmd]\\d+[\\],]");

    /** 이 사람에게 지금 근무표 일이 있는가 — 코드가 센다({@code RosterTurnContext}). */
    @FunctionalInterface
    public interface RosterWork {
        boolean active(UUID userId);

        RosterWork NONE = userId -> false;
    }
    /**
     * 일정과 무관한 말에 모델 없이 하는 답. 할 수 있는 일만 말한다(화면 문구 규칙). "이거 어떻게 써?" 같은 앱 질문도 여기로 오므로
     * 하는 일을 짧고 넓게 말한다 — 기능을 늘어놓지 않는다.
     */
    static final String OFF_TOPIC = "저는 Omni예요. 개인·모임 일정부터 앱 설정까지, 하고 싶은 일을 편하게 말해 주세요.";

    private final DecisionGateway decisions;
    private final PromptSource prompts;
    private final RosterWork rosterWork;

    public JevTurnRouter(DecisionGateway decisions, PromptSource prompts) {
        this(decisions, prompts, RosterWork.NONE);
    }

    @Override
    public Route route(AgentPrincipal principal, String defaultAgentKey, List<AgentMessage> history, String text) {
        if (principal.channel() != AgentChannel.APP
                || !AssistantAgents.GUIDE.key().equals(defaultAgentKey)) {
            return Route.to(defaultAgentKey, "not-routed");
        }
        Decision decision;
        try {
            decision = decisions.decide(new DecisionRequest(
                    stateOf(history, text),
                    Map.of(
                            "action",
                            DecisionQuestion.Choice.parse(prompts.current().text("agent-route")),
                            "mixed",
                            new DecisionQuestion.YesNo(
                                    prompts.current().text("agent-mixed").strip())),
                    java.util.Optional.of(
                            new AiCaller(principal.userId(), prompts.current().version("agent-route"), false))));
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
        boolean pickedScheduleWork =
                isScheduleWork(action.choice()) && PICKED_ITEM.matcher(text).find();
        if (ROSTER_LOOKALIKES.contains(action.choice()) && !pickedScheduleWork) {
            boolean lowForRoster = action.confidence() < CONFIDENT_WITH_ROSTER;
            boolean rosterWords = ROSTER_WORDS.matcher(text).find();
            if ((lowForRoster || rosterWords) && rosterWork.active(principal.userId())) {
                return Route.to(defaultAgentKey, "guide-roster-context");
            }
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

    private static boolean isScheduleWork(String choice) {
        return choice.equals("MODIFY") || choice.equals("CREATE");
    }

    /** 앞 턴의 사람 말만 짧게 — "그거 30분 미루자"가 바꾸기인지 알려면 앞 말이 필요하다. 도구 결과는 싣지 않는다(일정 내용). */
    private static String stateOf(List<AgentMessage> history, String text) {
        String earlier = history.stream()
                .filter(message -> message.role() == AgentMessage.Role.USER)
                .map(AgentMessage::text)
                .collect(Collectors.joining(" / "));
        return (earlier.isBlank() ? "" : "EARLIER: " + earlier + "\n") + "INPUT: " + text;
    }
}
