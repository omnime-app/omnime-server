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
                registry());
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
}
