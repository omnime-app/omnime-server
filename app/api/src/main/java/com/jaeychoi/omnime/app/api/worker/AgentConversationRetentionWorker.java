package com.jaeychoi.omnime.app.api.worker;

import java.time.Clock;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.worker.run.WorkerRun;
import com.jaeychoi.omnime.domain.assistant.conversation.AgentTurnStore;
import com.jaeychoi.omnime.domain.assistant.conversation.ConversationStore;

import lombok.extern.slf4j.Slf4j;

/**
 * 보관 기간이 지난 에이전트 대화 기록을 지운다 — 이어지는 대화의 옛 줄·확인 카드도 하나씩 지우고, 말이 끊긴 대화는 참조와 함께
 * 지운다(대화가 시간으로 끊기지 않아서, 2026-11-09). 도구 결과에 일정 내용이 들어 있어 오래 두지 않는다(설계 Q6 추천: 30일). 비용
 * 장부(ai_usage_records)는 대화와 따로라 남는다.
 *
 * <p>턴 기록(agent_turns)도 같은 보관 기간으로, 그 도구 호출 줄(agent_tool_calls)은 더 짧게 지운다.
 *
 * <p>여러 대가 함께 돌아도 된다 — 지우기는 같은 조건의 DELETE 하나라 겹쳐도 결과가 같다.
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class AgentConversationRetentionWorker {

    private final ConversationStore conversations;
    private final AgentTurnStore turns;
    private final Duration retention;
    private final Duration toolCallRetention;
    private final Clock clock = Clock.systemUTC();

    public AgentConversationRetentionWorker(
            ConversationStore conversations,
            AgentTurnStore turns,
            @Value("${ai.conversation.retention}") Duration retention,
            @Value("${ai.conversation.tool-call-retention}") Duration toolCallRetention) {
        this.conversations = conversations;
        this.turns = turns;
        this.retention = retention;
        this.toolCallRetention = toolCallRetention;
    }

    @Scheduled(fixedDelayString = "${ai.conversation.retention-sweep}")
    void sweep() {
        try {
            int removed = conversations.deleteInactiveSince(clock.instant().minus(retention));
            AgentTurnStore.Pruned pruned = turns.prune(
                    clock.instant().minus(retention), clock.instant().minus(toolCallRetention));
            WorkerRun.processed(removed + pruned.turns() + pruned.toolCalls());
            if (removed > 0 || pruned.turns() > 0 || pruned.toolCalls() > 0) {
                log.info(
                        "removed {} agent conversation row(s), {} turn record(s), {} tool call record(s)",
                        removed,
                        pruned.turns(),
                        pruned.toolCalls());
            }
        } catch (RuntimeException failure) {
            WorkerRun.failed(failure);
            log.warn("agent conversation retention sweep failed: {}", failure.toString());
        }
    }
}
