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
    private final UUID conversation = UUID.randomUUID();
    private final AtomicReference<DecisionRequest> asked = new AtomicReference<>();

    private JevTurnRouter router(String choice, double confidence, double mixed) {
        return router(choice, confidence, mixed, JevTurnRouter.RosterWork.NONE);
    }

    private JevTurnRouter router(String choice, double confidence, double mixed, JevTurnRouter.RosterWork rosterWork) {
        return router(
                choice, confidence, mixed, rosterWork, JevTurnRouter.RosterSession.NONE, JevTurnRouter.GroupNames.NONE);
    }

    private JevTurnRouter router(
            String choice,
            double confidence,
            double mixed,
            JevTurnRouter.RosterWork rosterWork,
            JevTurnRouter.RosterSession rosterSession,
            JevTurnRouter.GroupNames groupNames) {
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
                rosterWork,
                rosterSession,
                groupNames);
    }

    private static PromptSource registry() {
        PromptCatalog bundled = PromptCatalog.bundled();
        return () -> bundled;
    }

    private TurnRouter.Route route(JevTurnRouter router, String text) {
        return router.route(app, conversation, "guide", List.of(AgentMessage.user("목요일에 뭐 있어?")), text);
    }

    // ── 앞 대화를 잇는가(2026-11-02, 기획 omni-multiturn-context) ──────────────────────────────────

    private final List<AgentMessage> morning = List.of(
            AgentMessage.user("(10 hours ago) 달님반 일정만 넣어 줘"),
            AgentMessage.assistant("달님반 일정 4개를 제안했어요. 아래 카드에서 확인해 주세요.", List.of()));

    /** 판정이 "잇는다" 확률 {@code yes}를 내는 앞문. */
    private JevTurnRouter continuing(double yes) {
        return new JevTurnRouter(
                request -> {
                    asked.set(request);
                    return new Decision(
                            Map.of(
                                    "action", new Decision.Answer("CREATE", 0.95, null),
                                    "mixed", new Decision.Answer(null, 0, 0.0),
                                    "continues", new Decision.Answer(null, 0, yes)),
                            "jev",
                            AiUsage.unreported());
                },
                registry());
    }

    @Test
    void aCompleteNewRequestHoursLaterLeavesTheEarlierTalkOut() {
        TurnRouter.Route route = continuing(0.1).route(app, conversation, "guide", morning, "11/6 저녁 7시 팀 회식");

        assertThat(route.continues()).isFalse();
        assertThat(route.agentKey()).isEqualTo("schedule");
        assertThat(route.reason()).isEqualTo("schedule-direct/new-topic");
        assertThat(asked.get().questions()).containsKeys("action", "mixed", "continues");
        assertThat(asked.get().state())
                .contains("EARLIER: (10 hours ago) 달님반 일정만 넣어 줘")
                .contains("LAST REPLY: 달님반 일정 4개를 제안했어요.")
                .contains("INPUT: 11/6 저녁 7시 팀 회식");
    }

    @Test
    void anUnsureOrFailedJudgementKeepsTheEarlierTalk() {
        assertThat(continuing(0.5)
                        .route(app, conversation, "guide", morning, "11/6 저녁 7시 팀 회식")
                        .continues())
                .isTrue();
        assertThat(continuing(0.29)
                        .cutBelow(0.2)
                        .route(app, conversation, "guide", morning, "11/6 회식")
                        .continues())
                .isTrue();
        JevTurnRouter failing = new JevTurnRouter(
                request -> {
                    throw new IllegalStateException("decision timed out");
                },
                registry());
        assertThat(failing.route(app, conversation, "guide", morning, "11/6 회식").continues())
                .isTrue();
    }

    /** 앞을 가리키는 말·짧은 대답은 묻지 않고 잇는다 — 판정이 끊자고 해도. */
    @Test
    void wordsThatPointBackAlwaysKeepTheEarlierTalk() {
        for (String text : List.of(
                "아까 보낸 사진에서 달님반 것만 넣어 줘", "그거 4시로 바꿔 줘", "응", "오후 3시야", "해님반 것도 넣어 줘", "그중 소풍만", "아니 반 상관없이 전부")) {
            asked.set(null);
            TurnRouter.Route route = continuing(0.0).route(app, conversation, "guide", morning, text);

            assertThat(route.continues()).as(text).isTrue();
            assertThat(asked.get() == null || !asked.get().questions().containsKey("continues"))
                    .as(text)
                    .isTrue();
        }
    }

    @Test
    void theFirstMessageOfAConversationIsNotAskedAboutEarlierTalk() {
        TurnRouter.Route route = continuing(0.0).route(app, conversation, "guide", List.of(), "11/6 저녁 7시 팀 회식");

        assertThat(route.continues()).isTrue();
        assertThat(asked.get().questions()).doesNotContainKey("continues");
    }

    /** 사진 턴은 길을 고르지 않고 잇는지만 묻는다. */
    @Test
    void aPhotoTurnOnlyAsksWhetherItContinues() {
        TurnRouter.Route route = continuing(0.1).photos(app, conversation, "guide", morning, "");

        assertThat(route.agentKey()).isEqualTo("guide");
        assertThat(route.reason()).isEqualTo("photos/new-topic");
        assertThat(asked.get().questions()).containsOnlyKeys("continues");
        assertThat(continuing(0.9)
                        .photos(app, conversation, "guide", morning, "")
                        .continues())
                .isTrue();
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

        TurnRouter.Route route =
                router("CREATE", 0.99, 0.0).route(messenger, conversation, "guide", List.of(), "금요일 회식");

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
        TurnRouter.Route route =
                router("MODIFY", 0.95, 0.0).route(app, conversation, "guide", askedTeamForACard(), "아니 러닝클럽으로");

        assertThat(route.agentKey()).isEqualTo("team");
        assertThat(route.reason()).isEqualTo("card-correction");
        assertThat(router("MODIFY", 0.95, 0.0)
                        .route(app, conversation, "guide", askedTeamForACard(), "내일 3시 치과 넣어 줘")
                        .reason())
                .as("고쳐 말하는 말이 아니면 판정대로")
                .isEqualTo("schedule-direct");
        assertThat(router("MODIFY", 0.95, 0.0)
                        .route(app, conversation, "guide", List.of(AgentMessage.user("목요일에 뭐 있어?")), "아니 금요일")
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

    /** 세션을 연 뒤 딴 일로 일정 카드가 섰다 — 근무표 만들기를 하다가 미용실을 넣었다(실측 11-02 roster-session-switch-resume). */
    private static List<AgentMessage> rosterSessionThenAScheduleCard() {
        com.fasterxml.jackson.databind.node.JsonNodeFactory nodes =
                com.fasterxml.jackson.databind.node.JsonNodeFactory.instance;
        return List.of(
                AgentMessage.user("12월 근무표 짜 줘"),
                AgentMessage.assistant("", List.of(new ToolCall("r1", "roster_session_set", nodes.objectNode()))),
                AgentMessage.toolResult("r1", "{\"session\":\"started\",\"ask\":\"어느 근무 규칙으로 만들까요?\",\"items\":[]}"),
                AgentMessage.assistant("어느 근무 규칙으로 만들까요?", List.of()),
                AgentMessage.user("내일 오후 3시 미용실 넣어 줘"),
                AgentMessage.assistant("", List.of(new ToolCall("c1", "ask_schedule", nodes.objectNode()))),
                AgentMessage.toolResult(
                        "c1",
                        "{\"summary\":\"제안했어요.\",\"finished\":true,\"items\":[{\"kind\":\"proposal\",\"ref\":\"p1\","
                                + "\"title\":\"미용실\",\"type\":\"CREATE\",\"applied\":false,"
                                + "\"waiting_because\":\"AUTOMATION_MODE\"}]}"),
                AgentMessage.assistant("아래 카드에서 확인해 주세요.", List.of()));
    }

    /**
     * 열린 근무표 만들기 세션은 딴 일의 카드보다 앞선다 — "아까 근무표 이어서 할게"의 "아까"가 고쳐 말하기로 읽혀 미용실 카드를 만든 일정 에이전트가
     * 받았다(실측 11-02, 2/2). 세션은 이 대화의 것만 본다.
     */
    @Test
    void resumingAnOpenRosterSessionGoesToTheRosterAgentEvenAfterACardFromADetour() {
        java.util.concurrent.atomic.AtomicReference<UUID> looked = new java.util.concurrent.atomic.AtomicReference<>();
        JevTurnRouter.RosterSession open = (conversationId, userId) -> {
            looked.set(conversationId);
            return userId.equals(app.userId());
        };
        JevTurnRouter router =
                router("MODIFY", 0.95, 0.0, JevTurnRouter.RosterWork.NONE, open, JevTurnRouter.GroupNames.NONE);

        TurnRouter.Route route =
                router.route(app, conversation, "guide", rosterSessionThenAScheduleCard(), "아까 근무표 이어서 할게, A 규칙으로");

        assertThat(route.agentKey()).isEqualTo("roster");
        assertThat(route.reason()).isEqualTo("roster-session");
        assertThat(looked).hasValue(conversation);
        assertThat(router.route(app, conversation, "guide", List.of(), "근무표 계속 하자")
                        .reason())
                .as("이어 가는 말이면 카드가 없어도")
                .isEqualTo("roster-session");
        assertThat(router.route(app, conversation, "guide", List.of(), "B 규칙으로 다시 할래")
                        .agentKey())
                .isEqualTo("roster");
    }

    /** 세션이 열려 있어도 근무 말이 아니면 원래 길이다 — 미용실 카드를 고치면 일정 에이전트, 새 일정은 판정대로. 세션이 없으면 근무 말도 판정대로. */
    @Test
    void anOpenRosterSessionDoesNotTakeOtherTalk() {
        JevTurnRouter withSession = router(
                "CREATE",
                0.95,
                0.0,
                JevTurnRouter.RosterWork.NONE,
                (conversationId, userId) -> true,
                JevTurnRouter.GroupNames.NONE);
        List<AgentMessage> history = rosterSessionThenAScheduleCard();

        assertThat(withSession
                        .route(app, conversation, "guide", history, "아니 4시로")
                        .reason())
                .as("미용실 카드를 고쳐 말한다")
                .isEqualTo("card-correction");
        assertThat(withSession
                        .route(app, conversation, "guide", history, "아니 4시로")
                        .agentKey())
                .isEqualTo("schedule");
        assertThat(withSession
                        .route(app, conversation, "guide", history, "금요일 7시 회식")
                        .reason())
                .isEqualTo("schedule-direct");
        assertThat(withSession
                        .route(app, conversation, "guide", history, "아까 그 토요일 근무 끝나고 7시 영화로")
                        .agentKey())
                .as("근무를 때로만 쓴 말은 근무 일이 아니다")
                .isEqualTo("schedule");
        assertThat(router("ROSTER", 0.95, 0.0)
                        .route(app, conversation, "guide", history, "아까 근무표 이어서 할게, A 규칙으로")
                        .reason())
                .as("세션이 없으면 근무 말은 일정 카드의 주인에게 가지 않고 판정대로")
                .isEqualTo("roster-direct");
    }

    /**
     * 내 모임 이름 + 모임 관리 말이면 판정이 일정 바꾸기여도 모임 에이전트다 — "러닝크루 이름 러닝으로 바꿔 줘"가 일정 에이전트로 가서 일정을 찾다
     * 끝났다(실측 11-02 card-edit-team-corrected, 2/2).
     */
    @Test
    void renamingOneOfMyGroupsGoesToTheTeamAgentEvenWhenReadAsAScheduleChange() {
        JevTurnRouter.GroupNames mine = userId -> List.of("러닝크루", "A");
        JevTurnRouter modify =
                router("MODIFY", 0.95, 0.0, JevTurnRouter.RosterWork.NONE, JevTurnRouter.RosterSession.NONE, mine);
        JevTurnRouter create =
                router("CREATE", 0.95, 0.0, JevTurnRouter.RosterWork.NONE, JevTurnRouter.RosterSession.NONE, mine);

        TurnRouter.Route route = modify.route(app, conversation, "guide", List.of(), "러닝크루 이름 러닝으로 바꿔 줘");

        assertThat(route.agentKey()).isEqualTo("team");
        assertThat(route.reason()).isEqualTo("team-named");
        assertThat(create.route(app, conversation, "guide", List.of(), "러닝크루에 지수 초대해 줘")
                        .reason())
                .isEqualTo("team-named");
        assertThat(modify.route(app, conversation, "guide", List.of(), "러닝크루 회식 7시로 옮겨 줘")
                        .reason())
                .as("모임 관리 말이 없으면 판정대로")
                .isEqualTo("schedule-direct");
        assertThat(modify.route(app, conversation, "guide", List.of(), "치과 이름 스케일링으로 바꿔 줘")
                        .reason())
                .as("내 모임 이름이 없으면 판정대로 — 한 글자 이름(A)은 찾지 않는다")
                .isEqualTo("schedule-direct");
        assertThat(modify.route(app, conversation, "guide", List.of(), "#러닝크루 정모[s2] 이름 바꿔 줘")
                        .reason())
                .as("일정을 집어 온 말은 그 일정이다")
                .isEqualTo("schedule-direct");
        assertThat(modify.route(app, conversation, "guide", List.of(), "새러닝크루 이름 바꿔 줘")
                        .reason())
                .as("다른 낱말 속의 이름은 아니다")
                .isEqualTo("schedule-direct");
    }
}
