package com.jaeychoi.omnime.app.api.config.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.AgentMessage;
import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;
import com.jaeychoi.omnime.domain.assistant.conversation.TurnRouter;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.Decision;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionRequest;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptCatalog;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptSource;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiUsage;

/** 확신이 높을 때만 안내를 건너뛴다 — 섞인 말·낮은 확신·판정 실패·앱 밖의 길은 언제나 안내다. */
class JevTurnRouterTest {
    private final AgentPrincipal app = AgentPrincipal.of(UUID.randomUUID(), AgentChannel.APP);
    private final AtomicReference<DecisionRequest> asked = new AtomicReference<>();

    private JevTurnRouter router(String choice, double confidence, double mixed) {
        return router(choice, confidence, mixed, JevTurnRouter.RosterWork.NONE);
    }

    private JevTurnRouter router(String choice, double confidence, double mixed, JevTurnRouter.RosterWork rosterWork) {
        return new JevTurnRouter(
                request -> {
                    asked.set(request);
                    return new Decision(
                            Map.of(
                                    "action",
                                    new Decision.Answer(choice, confidence, null),
                                    "mixed",
                                    new Decision.Answer(null, 0, mixed)),
                            "jev",
                            AiUsage.unreported());
                },
                registry(),
                rosterWork);
    }

    private static PromptSource registry() {
        PromptCatalog bundled = PromptCatalog.bundled();
        return () -> bundled;
    }

    private TurnRouter.Route route(JevTurnRouter router, String text) {
        return router.route(app, "guide", List.of(AgentMessage.user("목요일에 뭐 있어?")), text);
    }

    @Test
    void aSinglePlainChangeGoesStraightToTheScheduleAgent() {
        assertThat(route(router("MODIFY", 0.93, 0.1), "그거 30분 미루자").agentKey()).isEqualTo("schedule");
        assertThat(asked.get().state()).contains("EARLIER: 목요일에 뭐 있어?").contains("INPUT: 그거 30분 미루자");
    }

    @Test
    void groupWorkGoesStraightToTheTeamAgent() {
        assertThat(route(router("GROUP", 0.95, 0.0), "@러닝크루 토요일 러닝").agentKey()).isEqualTo("team");
    }

    /** 근무 말은 보기 질문까지 근무 에이전트로 — 안내에는 근무 읽기 도구가 없다(2026-10-30). */
    @Test
    void rosterTalkGoesStraightToTheRosterAgent() {
        TurnRouter.Route route = route(router("ROSTER", 0.93, 0.0), "24일 오픈 누구야?");

        assertThat(route.agentKey()).isEqualTo("roster");
        assertThat(route.reason()).isEqualTo("roster-direct");
        assertThat(route(router("ROSTER", 0.6, 0.0), "근무 그거").agentKey()).isEqualTo("guide");
    }

    /** 앞문의 보기에 근무가 있고, 모임은 근무 말을 뺀다 — 판정 모델은 보기 글만 읽는다. */
    @Test
    void theFrontDoorOffersRosterAndKeepsShiftsOutOfGroup() {
        String text = PromptCatalog.bundled().text("agent-route");

        assertThat(text).contains("\nROSTER: ", "is ROSTER, even a question", "Any other message about a group");
        assertThat(text.lines()
                        .filter(line -> line.startsWith("GROUP:"))
                        .findFirst()
                        .orElseThrow())
                .startsWith("GROUP: Anything else about a group");
    }

    /** 설정 말은 설정 카드와 일정 알림 바꾸기를 함께 든 일정 에이전트로 — "모임 알림"이어도 모임 에이전트가 아니다. */
    @Test
    void settingsGoStraightToTheScheduleAgent() {
        TurnRouter.Route route = route(router("SETTINGS", 0.92, 0.0), "모임 알림 꺼 줘");

        assertThat(route.agentKey()).isEqualTo("schedule");
        assertThat(route.reason()).isEqualTo("settings-direct");
    }

    @Test
    void aQuestionGoesToTheGuideWithReadingToolsOnly() {
        assertThat(route(router("VIEW", 0.9, 0.0), "이번 주 바빠?").agentKey()).isEqualTo("guide_read_only");
    }

    @Test
    void smallTalkIsAnsweredWithoutAModel() {
        TurnRouter.Route route = route(router("NONE", 0.95, 0.0), "오늘 저녁 뭐 먹지?");

        assertThat(route.fixedAnswer()).contains(JevTurnRouter.OFF_TOPIC);
    }

    @Test
    void lowConfidenceMixedRequestsAndFailuresAllGoToTheGuide() {
        assertThat(route(router("MODIFY", 0.6, 0.0), "음 그거").agentKey()).isEqualTo("guide");
        assertThat(route(router("CREATE", 0.95, 0.8), "치과 넣고 회의 취소해").agentKey())
                .isEqualTo("guide");
        assertThat(route(router("GROUP", 0.6, 0.0), "모임 그거").agentKey()).isEqualTo("guide");
        JevTurnRouter failing = new JevTurnRouter(
                request -> {
                    throw new IllegalStateException("decision timed out");
                },
                registry());
        assertThat(route(failing, "내일 3시 치과").reason()).isEqualTo("front-door-failed");
    }

    @Test
    void onlyTheAppConversationIsRouted() {
        AgentPrincipal messenger = AgentPrincipal.messenger(UUID.randomUUID(), UUID.randomUUID());

        TurnRouter.Route route = router("CREATE", 0.99, 0.0).route(messenger, "guide", List.of(), "금요일 회식");

        assertThat(route.agentKey()).isEqualTo("guide");
        assertThat(asked.get()).isNull();
    }
    // ---- 근무표 일이 있는 사람(실측 10-31) ----

    /** 실측 10-31에 앞문이 근무 아닌 쪽으로 보낸 말과 그때 갈 법한 판정 — 맥락 없는 짧은 근무 말이다. */
    private static final List<String[]> ROSTER_TALK = List.of(
            new String[] {"안 한 사람한테 다시 알려 줘", "GROUP"},
            new String[] {"신청 마감해 줘", "GROUP"},
            new String[] {"민지랑 서연 거 거절해 줘", "GROUP"},
            new String[] {"신청 마감 이틀 늘려 줘", "MODIFY"},
            new String[] {"다 승인해 줘", "NONE"},
            new String[] {"14일도 안 돼", "MODIFY"},
            new String[] {"주말에는 쉬고 싶어", "NONE"},
            new String[] {"내 요청 취소해 줘", "MODIFY"},
            new String[] {"나한테 온 거 있어?", "VIEW"});

    /**
     * 근무표 일이 있는 사람의 맥락 없는 근무 말은 앞문이 근무 아닌 쪽으로 꽤 확신해도(0.85) 안내가 받는다 — 안내는 지시문 끝의 근무 맥락 줄을 보고
     * {@code ask_roster}로 맡긴다. 판정이 근무라고 하면 그대로 근무 에이전트로 바로 간다.
     */
    @Test
    void contextFreeRosterTalkOfSomeoneWithRosterWorkReachesTheGuideNotAnotherAgent() {
        for (String[] talk : ROSTER_TALK) {
            TurnRouter.Route route = route(router(talk[1], 0.85, 0.0, userId -> true), talk[0]);

            assertThat(route.agentKey()).as(talk[0]).isEqualTo("guide");
            assertThat(route.reason()).as(talk[0]).isEqualTo("guide-roster-context");
            assertThat(route.fixedAnswer()).as(talk[0]).isEmpty();
        }
        assertThat(route(router("ROSTER", 0.85, 0.0, userId -> true), "신청 마감해 줘")
                        .agentKey())
                .isEqualTo("roster");
    }

    /**
     * 근무표 일에 쓰는 말(신청·마감·요청·"온 거")은 앞문이 근무 아닌 쪽으로 확신해도(0.95) 근무표 일이 있는 사람이면 안내가 받는다(실측 10-31 두 번째:
     * "신청 마감 이틀 늘려 줘"가 일정 에이전트로, "나한테 온 거 있어?"가 읽기 안내로 갔다). 그런 말이 없는 확신 있는 말은 그대로 바로 간다.
     */
    @Test
    void rosterWordsOfSomeoneWithRosterWorkReachTheGuideEvenWhenSure() {
        for (String[] talk : List.of(
                new String[] {"신청 마감 이틀 늘려 줘", "MODIFY"},
                new String[] {"내 요청 취소해 줘", "MODIFY"},
                new String[] {"나한테 온 거 있어?", "VIEW"},
                new String[] {"민지 근무 맡을게", "NONE"})) {
            assertThat(route(router(talk[1], 0.95, 0.0, userId -> true), talk[0])
                            .reason())
                    .as(talk[0])
                    .isEqualTo("guide-roster-context");
            assertThat(route(router(talk[1], 0.95, 0.0, userId -> false), talk[0])
                            .reason())
                    .as("근무표 일이 없으면 " + talk[0])
                    .isNotEqualTo("guide-roster-context");
        }
        assertThat(route(router("MODIFY", 0.95, 0.0, userId -> true), "치과 다음 주 화요일로 옮겨 줘")
                        .reason())
                .isEqualTo("schedule-direct");
    }

    /** 근무표 일이 없으면 같은 판정이 전과 같은 길이다 — 맥락은 근무 쪽으로 기울이기만 하고 모르는 사람의 길은 바꾸지 않는다. */
    @Test
    void withoutRosterWorkTheSameDecisionsRouteAsBefore() {
        List<String> routes = ROSTER_TALK.stream()
                .map(talk -> route(router(talk[1], 0.85, 0.0, userId -> false), talk[0])
                        .reason())
                .toList();

        assertThat(routes)
                .containsExactly(
                        "team-direct",
                        "team-direct",
                        "team-direct",
                        "schedule-direct",
                        "fixed",
                        "schedule-direct",
                        "fixed",
                        "schedule-direct",
                        "guide-read-only");
    }

    /**
     * 실측의 일정·모임·잡담 문항(근무표 일이 없는 사람)은 전과 같은 길이다. 근무표 일이 있어도 확신이 높은(0.9 이상) 모임·일정 말은 바로 가고 —
     * "모임 투표 열어 줘"는 모임 에이전트다 — 근무 맥락을 세지도 않는다.
     */
    @Test
    void benchScheduleAndGroupInputsKeepTheirRoutes() {
        List<Object[]> bench = List.of(
                new Object[] {"다음 주 수요일 저녁 7시 강남에서 회식", "CREATE", 0.95, "schedule-direct"},
                new Object[] {"금요일까지 보고서 초안 제출해야 해", "CREATE", 0.93, "schedule-direct"},
                new Object[] {"치과 다음 주 화요일로 옮겨 줘", "MODIFY", 0.92, "schedule-direct"},
                new Object[] {"@러닝크루[t1] 토요일 아침 7시 한강 러닝, 민수랑", "GROUP", 0.96, "team-direct"},
                new Object[] {"러닝크루에 다음 주 저녁에 언제 되는지 물어봐 줘", "GROUP", 0.91, "team-direct"},
                new Object[] {"모임 투표 열어 줘", "GROUP", 0.95, "team-direct"},
                new Object[] {"이번 주 일정 뭐야", "VIEW", 0.94, "guide-read-only"},
                new Object[] {"고마워", "NONE", 0.97, "fixed"},
                new Object[] {"모임 알림 꺼 줘", "SETTINGS", 0.85, "settings-direct"});
        java.util.concurrent.atomic.AtomicInteger counted = new java.util.concurrent.atomic.AtomicInteger();
        JevTurnRouter.RosterWork counting = userId -> {
            counted.incrementAndGet();
            return true;
        };

        for (Object[] input : bench) {
            String text = (String) input[0];
            String choice = (String) input[1];
            double confidence = (double) input[2];
            assertThat(route(router(choice, confidence, 0.0, userId -> false), text)
                            .reason())
                    .as(text)
                    .isEqualTo(input[3]);
            assertThat(route(router(choice, confidence, 0.0, counting), text).reason())
                    .as("근무표 일이 있어도 " + text)
                    .isEqualTo(input[3]);
        }
        assertThat(counted).as("확신이 높거나 설정이면 근무 맥락을 세지 않는다").hasValue(0);
    }

    /** 근무표 일이 있어도 덜 확신한 모임 말은 안내가 받는다 — 안내가 모임 일이면 ask_team으로 맡긴다. 일정을 집어 온 바꾸기는 그대로 바로 간다. */
    @Test
    void lessSureGroupTalkGoesToTheGuideButAPickedScheduleStaysDirect() {
        assertThat(route(router("GROUP", 0.85, 0.0, userId -> true), "모임 투표 열어 줘")
                        .agentKey())
                .isEqualTo("guide");
        assertThat(route(router("MODIFY", 0.85, 0.0, userId -> true), "#치과[s2] 4시로")
                        .reason())
                .isEqualTo("schedule-direct");
        assertThat(route(router("MODIFY", 0.85, 0.0, userId -> true), "#치과[s2, 메모] 4시로")
                        .reason())
                .isEqualTo("schedule-direct");
    }

    /** 근무를 때로만 쓴 만들기("토요일 근무 끝나고 7시 영화")는 근무표 일이 있어도 일정 에이전트가 받는다(실측 10-31). */
    @Test
    void aPlanAfterWorkIsANewScheduleEvenWithRosterWork() {
        assertThat(route(router("CREATE", 0.9, 0.0, userId -> true), "토요일 근무 끝나고 7시 영화")
                        .reason())
                .isEqualTo("schedule-direct");
        assertThat(route(router("CREATE", 0.9, 0.0, userId -> true), "퇴근하고 헬스").reason())
                .isEqualTo("schedule-direct");
        assertThat(route(router("MODIFY", 0.9, 0.0, userId -> true), "토요일 근무 끝나고로 바꿔 줘")
                        .reason())
                .as("만들기가 아니면 그대로 안내")
                .isEqualTo("guide-roster-context");
    }

    private static List<AgentMessage> askedTeamForACard() {
        com.fasterxml.jackson.databind.node.JsonNodeFactory nodes =
                com.fasterxml.jackson.databind.node.JsonNodeFactory.instance;
        return List.of(
                AgentMessage.user("러닝크루 이름 러닝으로 바꿔 줘"),
                AgentMessage.assistant("", List.of(new ToolCall("c1", "ask_team", nodes.objectNode()))),
                AgentMessage.toolResult(
                        "c1",
                        "{\"summary\":\"카드를 만들었어요.\",\"finished\":true,\"items\":[{\"kind\":\"edit_team\","
                                + "\"ref\":\"a1\",\"waiting_for\":\"the user to confirm on the card\"}]}"),
                AgentMessage.assistant("러닝으로 바꾸는 카드를 준비했어요.", List.of()));
    }

    /** 앞 카드를 고쳐 말하면 판정과 상관없이 그 카드를 만든 에이전트가 받는다 — "아니 러닝클럽으로"가 일정 에이전트로 갔다(실측 10-31). */
    @Test
    void aCorrectionOfAWaitingCardGoesToTheAgentThatMadeIt() {
        TurnRouter.Route route = router("MODIFY", 0.95, 0.0).route(app, "guide", askedTeamForACard(), "아니 러닝클럽으로");

        assertThat(route.agentKey()).isEqualTo("team");
        assertThat(route.reason()).isEqualTo("card-correction");
        assertThat(router("MODIFY", 0.95, 0.0)
                        .route(app, "guide", askedTeamForACard(), "내일 3시 치과 넣어 줘")
                        .reason())
                .as("고쳐 말하는 말이 아니면 판정대로")
                .isEqualTo("schedule-direct");
        assertThat(router("MODIFY", 0.95, 0.0)
                        .route(app, "guide", List.of(AgentMessage.user("목요일에 뭐 있어?")), "아니 금요일")
                        .reason())
                .as("기다리는 카드가 없으면 판정대로")
                .isEqualTo("schedule-direct");
    }

    /** 바로 맡은 턴이면 카드 도구로 만든 에이전트를 안다 — 한 에이전트에만 있는 도구일 때. 여럿에 있는 도구(propose_update)는 모른다. */
    @Test
    void theCardMakerOfADirectTurnIsKnownByItsTool() {
        com.fasterxml.jackson.databind.node.JsonNodeFactory nodes =
                com.fasterxml.jackson.databind.node.JsonNodeFactory.instance;
        String waiting = "{\"items\":[{\"kind\":\"proposal\",\"ref\":\"p1\",\"type\":\"CREATE\",\"applied\":false,"
                + "\"waiting_because\":\"AUTOMATION_MODE\"}]}";

        assertThat(JevTurnRouter.cardMaker(List.of(
                        AgentMessage.user("내일 3시 미용실"),
                        AgentMessage.assistant("", List.of(new ToolCall("c1", "propose_creates", nodes.objectNode()))),
                        AgentMessage.toolResult("c1", waiting))))
                .contains("schedule");
        assertThat(JevTurnRouter.cardMaker(List.of(
                        AgentMessage.user("치과 4시로"),
                        AgentMessage.assistant("", List.of(new ToolCall("c1", "propose_update", nodes.objectNode()))),
                        AgentMessage.toolResult("c1", waiting))))
                .isEmpty();
    }
}
