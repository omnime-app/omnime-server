package com.jaeychoi.omnime.domain.assistant.conversation;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.AgentMessage;
import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;

/**
 * 모델을 부르기 전에 이 턴을 누가 맡을지 고른다(앞문). 분명한 말은 오케스트레이터(안내)를 건너뛰고 전문 에이전트로 바로 보내고, 일정과
 * 무관한 잡담은 모델 없이 정해 둔 한 줄로 끝낸다. 확신이 낮거나 여러 일이 섞이면 언제나 안내다 — 정확도를 깎지 않는다.
 *
 * <p>고르는 쪽은 싸고 출력이 없는 판정기(지금은 Jev)가 채운다. 실측(10-27): 요청 하나 0.58원 → 0.38원, 정확도 그대로.
 */
public interface TurnRouter {

    /**
     * @param agentKey 맡을 에이전트. {@code fixedAnswer}가 있으면 쓰지 않는다
     * @param fixedAnswer 모델 없이 끝낼 때의 답
     * @param reason 기록에 남길 까닭(어느 길로 갔나)
     * @param continues 이 말이 앞 대화를 잇는가 — 아니면 앞 줄을 싣지 않는다(기획 omni-multiturn-context 2026-11-02, "무작정 다
     *     보내면 오히려 잘못 해석한다"). 모르면 잇는다 — 잘못 끊으면 "그거"를 못 찾아 바로 틀린다
     */
    record Route(String agentKey, Optional<String> fixedAnswer, String reason, boolean continues) {
        public Route {
            Objects.requireNonNull(agentKey, "agentKey");
            fixedAnswer = fixedAnswer == null ? Optional.empty() : fixedAnswer;
            reason = reason == null ? "" : reason;
        }

        public static Route to(String agentKey, String reason) {
            return new Route(agentKey, Optional.empty(), reason, true);
        }

        public static Route answered(String agentKey, String answer, String reason) {
            return new Route(agentKey, Optional.of(answer), reason, true);
        }

        /** 앞 대화를 잇지 않는다 — 까닭 끝에 {@code /new-topic}을 붙여 기록에서 보이게. */
        public Route newTopic() {
            return new Route(agentKey, fixedAnswer, reason + "/new-topic", false);
        }
    }

    /**
     * @param conversationId 이 턴이 이어 가는 대화 — 그 대화에 열린 일(근무표 만들기 세션 등)을 앞문이 본다
     */
    Route route(
            AgentPrincipal principal,
            UUID conversationId,
            String defaultAgentKey,
            List<AgentMessage> history,
            String text);

    /**
     * 사진이 붙은 턴 — 길은 고르지 않고(사진은 맡긴 에이전트가 직접 본다) 앞 대화를 잇는지만 본다. 기본은 잇는다.
     */
    default Route photos(
            AgentPrincipal principal,
            UUID conversationId,
            String defaultAgentKey,
            List<AgentMessage> history,
            String text) {
        return Route.to(defaultAgentKey, "photos");
    }

    /** 고르지 않는다 — 언제나 부른 쪽이 정한 에이전트. */
    TurnRouter DEFAULT =
            (principal, conversationId, defaultAgentKey, history, text) -> Route.to(defaultAgentKey, "default");
}
