package com.jaeychoi.omnime.app.api.worker;

import java.time.Clock;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.worker.run.WorkerRun;
import com.jaeychoi.omnime.domain.assistant.conversation.ConversationStore;

import lombok.extern.slf4j.Slf4j;

/**
 * 보관 기간이 지난 에이전트 대화를 지운다 — 줄과 참조 표가 함께 지워진다. 도구 결과에 일정 내용이 들어 있어 오래 두지 않는다(설계
 * Q6 추천: 30일). 비용 장부(ai_usage_records)는 대화와 따로라 남는다.
 *
 * <p>여러 대가 함께 돌아도 된다 — 지우기는 같은 조건의 DELETE 하나라 겹쳐도 결과가 같다.
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class AgentConversationRetentionWorker {

    private final ConversationStore conversations;
    private final Duration retention;
    private final Clock clock = Clock.systemUTC();

    public AgentConversationRetentionWorker(
            ConversationStore conversations, @Value("${ai.conversation.retention}") Duration retention) {
        this.conversations = conversations;
        this.retention = retention;
    }

    @Scheduled(fixedDelayString = "${ai.conversation.retention-sweep}")
    void sweep() {
        try {
            int removed = conversations.deleteInactiveSince(clock.instant().minus(retention));
            WorkerRun.processed(removed);
            if (removed > 0) {
                log.info("removed {} agent conversation(s) older than {}", removed, retention);
            }
        } catch (RuntimeException failure) {
            WorkerRun.failed(failure);
            log.warn("agent conversation retention sweep failed: {}", failure.toString());
        }
    }
}
