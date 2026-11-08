package com.jaeychoi.omnime.infrastructure.persistence.assistant;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.AgentMessage;
import com.jaeychoi.omnime.domain.assistant.conversation.AgentConversation;
import com.jaeychoi.omnime.domain.assistant.conversation.ConversationStore;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.support.common.UuidV7;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 대화와 그 줄. 모든 조회·쓰기는 대화 주인으로 거른다 — 남의 대화 id를 넣으면 없는 것과 같다.
 *
 * <p>포트 구현은 {@code final}이라 {@code @Transactional} 프록시를 쓸 수 없다. 줄을 붙이는 일(번호 읽기 → 줄 넣기 → 마지막 말
 * 시각 고치기)은 한 트랜잭션이어야 하므로 {@link TransactionTemplate}으로 묶는다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaConversationStore implements ConversationStore {

    private final AiConversationJpaRepository conversations;
    private final AiConversationMessageJpaRepository messages;
    private final AiPendingActionJpaRepository pendingActions;
    private final ObjectMapper json;
    private final TransactionTemplate transactions;

    @Override
    public Optional<AgentConversation> latest(UUID userId, AgentChannel channel) {
        return conversations
                .findFirstByUserIdAndChannelOrderByLastMessageAtDesc(userId, channel)
                .map(AiConversationEntity::toDomain);
    }

    /** 바로 내보낸다 — 같은 실행 안에서 참조 표(JDBC)가 곧 이 행을 주인 확인에 쓴다. */
    @Override
    public AgentConversation start(UUID userId, AgentChannel channel, Instant at) {
        return conversations
                .saveAndFlush(new AiConversationEntity(UuidV7.generate(), userId, channel, at))
                .toDomain();
    }

    @Override
    public void append(UUID conversationId, UUID ownerId, String agentKey, List<AgentMessage> lines, Instant at) {
        transactions.executeWithoutResult(status -> appendInTransaction(conversationId, ownerId, agentKey, lines, at));
    }

    private void appendInTransaction(
            UUID conversationId, UUID ownerId, String agentKey, List<AgentMessage> lines, Instant at) {
        Optional<AiConversationEntity> conversation = conversations.findByIdAndUserId(conversationId, ownerId);
        if (conversation.isEmpty() || lines.isEmpty()) {
            return;
        }
        int seq = messages.lastSeq(conversationId);
        List<AiConversationMessageEntity> rows = new ArrayList<>();
        for (AgentMessage line : lines) {
            rows.add(new AiConversationMessageEntity(
                    UuidV7.generate(),
                    conversationId,
                    ++seq,
                    line.role(),
                    agentKey,
                    line.toolCallId().orElse(null),
                    line.text(),
                    line.toolCalls().isEmpty() ? null : write(line.toolCalls()),
                    at));
        }
        messages.saveAll(rows);
        conversation.get().touch(at);
        conversations.save(conversation.get());
    }

    @Override
    public List<AgentMessage> lastMessages(UUID conversationId, UUID ownerId, int limit) {
        if (conversations.findByIdAndUserId(conversationId, ownerId).isEmpty()) {
            return List.of();
        }
        List<AgentMessage> lines =
                new ArrayList<>(messages.newestFirst(conversationId, PageRequest.of(0, limit)).stream()
                        .map(this::toDomain)
                        .toList());
        Collections.reverse(lines);
        return List.copyOf(lines);
    }

    @Override
    public List<Line> lastLines(UUID conversationId, UUID ownerId, int limit) {
        if (conversations.findByIdAndUserId(conversationId, ownerId).isEmpty()) {
            return List.of();
        }
        List<Line> lines = new ArrayList<>(messages.newestFirst(conversationId, PageRequest.of(0, limit)).stream()
                .map(row -> new Line(toDomain(row), Optional.ofNullable(row.createdAt())))
                .toList());
        Collections.reverse(lines);
        return List.copyOf(lines);
    }

    @Override
    public int deleteInactiveSince(Instant before) {
        // 대화는 시간으로 끊기지 않아 한 사람의 대화 하나가 오래 이어진다(2026-11-09). 대화 단위로만 지우면 자주 쓰는 사람의 옛 줄이
        // 남으므로 보관 기간이 지난 줄·확인 카드를 하나씩 지우고, 그다음 말이 끊긴 대화를 지운다.
        Integer removed = transactions.execute(status -> messages.deleteCreatedBefore(before)
                + pendingActions.deleteCreatedBefore(before)
                + conversations.deleteInactiveSince(before));
        return removed == null ? 0 : removed;
    }

    private AgentMessage toDomain(AiConversationMessageEntity row) {
        return new AgentMessage(
                row.role(),
                row.content(),
                row.toolCallsJson() == null ? List.of() : read(row.toolCallsJson()),
                Optional.ofNullable(row.toolCallId()));
    }

    private String write(List<ToolCall> calls) {
        ArrayNode array = json.createArrayNode();
        for (ToolCall call : calls) {
            array.addObject().put("id", call.id()).put("name", call.name()).set("arguments", call.arguments());
        }
        try {
            return json.writeValueAsString(array);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("tool calls could not be serialized", failure);
        }
    }

    private List<ToolCall> read(String text) {
        try {
            List<ToolCall> calls = new ArrayList<>();
            for (JsonNode node : json.readTree(text)) {
                calls.add(new ToolCall(node.get("id").asText(), node.get("name").asText(), node.get("arguments")));
            }
            return List.copyOf(calls);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("tool calls could not be read", failure);
        }
    }
}
