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

    /** 보관 기간이 지난 대화를 지운다. 참조와 줄도 함께 지워진다. */
    int deleteInactiveSince(Instant before);
}
