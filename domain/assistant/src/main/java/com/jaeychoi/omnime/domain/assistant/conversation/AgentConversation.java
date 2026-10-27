package com.jaeychoi.omnime.domain.assistant.conversation;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.AgentChannel;

/** 한 사람의 대화 하나. 참조 표와 대화 줄이 여기에 묶인다 — 다른 대화의 참조는 풀리지 않는다. */
public record AgentConversation(UUID id, UUID userId, AgentChannel channel, Instant startedAt, Instant lastMessageAt) {
    public AgentConversation {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(startedAt, "startedAt");
        Objects.requireNonNull(lastMessageAt, "lastMessageAt");
    }
}
