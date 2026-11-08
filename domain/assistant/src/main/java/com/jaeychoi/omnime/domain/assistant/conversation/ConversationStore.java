package com.jaeychoi.omnime.domain.assistant.conversation;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.AgentMessage;

/**
 * 대화와 그 줄들을 남기는 곳. 모델 말·도구 호출·도구 결과를 그대로 남긴다 — 다음 요청 때 그대로 다시 보내야 해서.
 *
 * <p>본문은 일정 내용을 담으니 잠가서 둔다. 모든 조회는 대화 주인으로 거른다.
 */
public interface ConversationStore {
    Optional<AgentConversation> latest(UUID userId, AgentChannel channel);

    AgentConversation start(UUID userId, AgentChannel channel, Instant at);

    /** 끝에 붙이고 마지막 말 시각을 고친다. 주인이 아니면 아무것도 하지 않는다. */
    void append(UUID conversationId, UUID ownerId, String agentKey, List<AgentMessage> messages, Instant at);

    /** 끝에서부터 {@code limit}줄을 시간 순서로. 주인이 아니면 빈 목록. */
    List<AgentMessage> lastMessages(UUID conversationId, UUID ownerId, int limit);

    /** 줄 하나와 그 줄을 남긴 때. 때를 모르는 저장소는 비워 둔다. */
    record Line(AgentMessage message, Optional<Instant> at) {}

    /**
     * {@link #lastMessages}와 같은 줄을 남긴 때와 함께 — 앞 말이 얼마나 오래됐는지 모델과 앞문이 알게(기획 omni-multiturn-context
     * 2026-11-02). 기본은 때를 모른다.
     */
    default List<Line> lastLines(UUID conversationId, UUID ownerId, int limit) {
        return lastMessages(conversationId, ownerId, limit).stream()
                .map(message -> new Line(message, Optional.<Instant>empty()))
                .toList();
    }

    /**
     * 보관 기간이 지난 것을 지운다 — 그 전에 남긴 줄·확인 카드는 대화가 이어지는 중이어도 지우고, 그 전부터 말이 없는 대화는 참조와 함께
     * 지운다. 대화가 시간으로 끊기지 않아 대화 단위로만 지우면 자주 쓰는 사람의 옛 줄이 남는다(2026-11-09).
     */
    int deleteInactiveSince(Instant before);
}
