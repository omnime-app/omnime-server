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
        return router(choice, confidence, mixed, JevTurnRouter.GroupNames.NONE);
    }

    private JevTurnRouter router(String choice, double confidence, double mixed, JevTurnRouter.GroupNames groupNames) {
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
    void anUnsureJudgementKeepsTheEarlierTalkButAFailureLeavesItOut() {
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
        // 판정을 못 부르면 며칠 전 말이 확인 없이 붙지 않게 끊는다(2026-11-09, 시간으로 끊지 않기).
        assertThat(failing.route(app, conversation, "guide", morning, "11/6 회식").continues())
                .isFalse();
    }

    /** 앞을 가리키는 말·짧은 대답도 판정에 묻는다 — 코드는 글자로 잇지 않는다(2026-11-09). 며칠 전 딴 얘기에 "그거"가 붙지 않게. */
    @Test
    void wordsThatPointBackAreAskedLikeAnyOtherWords() {
        for (String text : List.of("아까 보낸 사진에서 달님반 것만 넣어 줘", "그거 4시로 바꿔 줘", "응", "오후 3시야", "그중 소풍만")) {
            asked.set(null);
            TurnRouter.Route kept = continuing(0.9).route(app, conversation, "guide", morning, text);
            assertThat(kept.continues()).as(text).isTrue();
            assertThat(asked.get().questions()).as(text).containsKey("continues");

            assertThat(continuing(0.0)
                            .route(app, conversation, "guide", morning, text)
                            .continues())
                    .as(text)
                    .isFalse();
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

    /** 내 개인 근무(넣기·연장·합계)는 일정 에이전트가 바로 받는다 — 근무 에이전트가 없어졌다(2026-11-06). */
    @Test
    void myOwnShiftsGoStraightToTheScheduleAgent() {
        TurnRouter.Route route = route(router("SHIFT", 0.93, 0.0), "다음 주 월화 데이 근무 넣어 줘");

        assertThat(route.agentKey()).isEqualTo("schedule");
        assertThat(route.reason()).isEqualTo("shift-direct");
        assertThat(route(router("SHIFT", 0.6, 0.0), "근무 그거").agentKey()).isEqualTo("guide");
    }

    /** Omni가 하지 않는 일은 확신이 높으면 모델 없이 그 화면을 알려 주는 정해 둔 한 줄이다(2026-11-06, 문구는 사용자 확정). */
    @Test
    void workOutsideOmniIsAnsweredWithItsFixedLineWithoutAModel() {
        Map<String, String> lines = Map.of(
                "GROUP_ADMIN", "모임 관리는 Omni가 하지 않아요. ‘함께’ 탭의 모임 화면에서 할 수 있어요.",
                "ROSTER", "근무표는 Omni가 하지 않아요. 모임 화면의 ‘근무표’에서 할 수 있어요.",
                "SHARE", "일정 공유는 Omni가 하지 않아요. 일정의 ‘공유’ 메뉴에서 할 수 있어요.",
                "MEMO", "메모장은 Omni가 다루지 않아요. 입력창의 ‘메모장’에서 쓸 수 있어요.",
                "SETTINGS", "설정은 Omni가 바꾸지 않아요. ‘설정’ 탭에서 바꿀 수 있어요.");
        Map<String, String> said = Map.of(
                "GROUP_ADMIN", "러닝클럽 모임장 민수한테 넘겨 줘",
                "ROSTER", "12월 근무표 짜 줘",
                "SHARE", "치과 일정 민지한테 공유해 줘",
                "MEMO", "우유 사기 메모해 줘",
                "SETTINGS", "알림 꺼 줘");

        lines.forEach((choice, line) -> {
            TurnRouter.Route route = route(router(choice, 0.9, 0.0), said.get(choice));

            assertThat(route.fixedAnswer()).as(choice).contains(line);
            assertThat(route.reason()).as(choice).isEqualTo("outside-omni");
            assertThat(OutsideOmni.valueOf(choice).line()).isEqualTo(line);
        });
        assertThat(route(router("SETTINGS", 0.6, 0.0), "알림 그거").fixedAnswer())
                .as("확신이 낮으면 안내가 받는다")
                .isEmpty();
        assertThat(route(router("SHARE", 0.95, 0.8), "치과 넣고 공유도 해 줘").fixedAnswer())
                .as("섞인 말은 안내가 받는다")
                .isEmpty();
    }

    /** 일정을 집어 온 말이면 Omni 밖 일로 판정돼도 한 줄로 끝내지 않고 안내가 받는다 — 그 일정의 일일 수 있다. */
    @Test
    void aPickedScheduleIsNotAnsweredWithTheOutsideLine() {
        TurnRouter.Route route = route(router("SETTINGS", 0.95, 0.0), "#치과[s2] 알림 꺼 줘");

        assertThat(route.fixedAnswer()).isEmpty();
        assertThat(route.agentKey()).isEqualTo("guide");
        assertThat(route.reason()).isEqualTo("guide-outside-picked");
    }

    /** 근무를 때로만 쓴 만들기("토요일 근무 끝나고 7시 영화")는 근무표로 판정돼도 새 일정이다(실측 10-31). */
    @Test
    void aPlanAfterWorkIsANewScheduleEvenWhenReadAsRoster() {
        assertThat(route(router("ROSTER", 0.9, 0.0), "토요일 근무 끝나고 7시 영화").agentKey())
                .isEqualTo("schedule");
        assertThat(route(router("CREATE", 0.9, 0.0), "퇴근하고 헬스").reason()).isEqualTo("schedule-direct");
    }

    /** 앞문의 보기 — 개인 근무는 SHIFT, 근무표·모임 관리·공유·메모장·설정은 Omni 밖 일이다. 판정 모델은 보기 글만 읽는다. */
    @Test
    void theFrontDoorOffersShiftAndTheOutsideChoices() {
        String text = PromptCatalog.bundled().text("agent-route");

        assertThat(text)
                .contains(
                        "\nSHIFT: ",
                        "\nGROUP_ADMIN: ",
                        "\nROSTER: ",
                        "\nSHARE: ",
                        "\nMEMO: ",
                        "\nSETTINGS: ",
                        "\"치과 알림 꺼 줘\") is MODIFY");
        for (OutsideOmni outside : OutsideOmni.values()) {
            assertThat(text).as(outside.name()).contains("\n" + outside.name() + ": ");
        }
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
        assertThat(route(failing, "내일 3시 치과").reason()).startsWith("front-door-failed");
    }

    @Test
    void onlyTheAppConversationIsRouted() {
        AgentPrincipal messenger = AgentPrincipal.messenger(UUID.randomUUID(), UUID.randomUUID());

        TurnRouter.Route route =
                router("CREATE", 0.99, 0.0).route(messenger, conversation, "guide", List.of(), "금요일 회식");

        assertThat(route.agentKey()).isEqualTo("guide");
        assertThat(asked.get()).isNull();
    }
    /** 실측의 일정·모임·잡담 문항은 전과 같은 길이다. 설정은 이제 Omni 밖 일이다(2026-11-06). */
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
                new Object[] {"모임 알림 꺼 줘", "SETTINGS", 0.85, "outside-omni"});

        for (Object[] input : bench) {
            String text = (String) input[0];
            String choice = (String) input[1];
            double confidence = (double) input[2];
            assertThat(route(router(choice, confidence, 0.0), text).reason())
                    .as(text)
                    .isEqualTo(input[3]);
        }
    }

    /** 일정을 집어 온 바꾸기는 바로 간다 — 집어 온 자리에 메모 꼬리가 붙어도 같다. */
    @Test
    void aPickedScheduleChangeStaysDirect() {
        assertThat(route(router("MODIFY", 0.85, 0.0), "#치과[s2] 4시로").reason()).isEqualTo("schedule-direct");
        assertThat(route(router("MODIFY", 0.85, 0.0), "#치과[s2, 메모] 4시로").reason())
                .isEqualTo("schedule-direct");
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

    /**
     * 내 모임 이름 + 모임 관리 말이면 판정이 일정 바꾸기여도 모임 에이전트다 — "러닝크루 이름 러닝으로 바꿔 줘"가 일정 에이전트로 가서 일정을 찾다
     * 끝났다(실측 11-02 card-edit-team-corrected, 2/2).
     */
    @Test
    void renamingOneOfMyGroupsGoesToTheTeamAgentEvenWhenReadAsAScheduleChange() {
        JevTurnRouter.GroupNames mine = userId -> List.of("러닝크루", "A");
        JevTurnRouter modify = router("MODIFY", 0.95, 0.0, mine);
        JevTurnRouter create = router("CREATE", 0.95, 0.0, mine);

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
