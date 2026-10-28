package com.jaeychoi.omnime.domain.assistant.conversation;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.AgentMessage;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;

import lombok.RequiredArgsConstructor;

/**
 * 지금 요청이 이어 갈 대화와, 모델에게 다시 보낼 앞 줄들.
 *
 * <p>같은 대화로 보는 때는 지금 규칙(대화 창)과 같다 — 마지막 말이 오늘(그 사람의 시간대)이거나, 마지막 말에서
 * {@code continuationGap} 안이면 이어 간다. 아니면 새 대화를 연다. 새 대화에는 앞 참조가 없다.
 *
 * <p>앞 줄은 글자 수 상한으로 자르되 <b>사용자 말에서 시작</b>하게 자른다. 도구 호출과 그 결과 사이를 끊으면
 * 짝을 잃은 결과가 남아 모델 API가 거절한다.
 *
 * <p>자르기 전에 앞 턴의 도구 결과를 줄인다({@link ToolResultCompaction}). 상한은 줄인 글로 센다 — 긴 도구 결과 하나가 상한을 채워 앞의 사람
 * 말을 밀어내지 않게. 도구 호출의 인자도 모델에게 가므로 함께 센다.
 */
@RequiredArgsConstructor
public final class OpenConversation {
    /** 한 번에 읽는 줄 수. 글자 수 상한에 닿기 전에 바닥나지 않을 만큼. */
    private static final int READ_LIMIT = 80;

    private final ConversationStore store;
    private final Clock clock;
    private final Duration continuationGap;
    private final int historyChars;
    private final ToolResultCompaction compaction;

    public record Opened(AgentConversation conversation, List<AgentMessage> history) {}

    public Opened open(UUID userId, AgentChannel channel, ZoneId zone) {
        Instant now = clock.instant();
        if (!channel.continuesConversation()) {
            return new Opened(store.start(userId, channel, now), List.of());
        }
        AgentConversation conversation = store.latest(userId, channel)
                .filter(latest -> continues(latest, now, zone))
                .orElseGet(() -> store.start(userId, channel, now));
        return new Opened(
                conversation, clip(compaction.compact(store.lastMessages(conversation.id(), userId, READ_LIMIT))));
    }

    private boolean continues(AgentConversation latest, Instant now, ZoneId zone) {
        boolean sameDay = LocalDate.ofInstant(latest.lastMessageAt(), zone).equals(LocalDate.ofInstant(now, zone));
        boolean close = Duration.between(latest.lastMessageAt(), now).compareTo(continuationGap) < 0;
        return sameDay || close;
    }

    private List<AgentMessage> clip(List<AgentMessage> messages) {
        int used = 0;
        int start = messages.size();
        for (int i = messages.size() - 1; i >= 0; i--) {
            used += sizeOf(messages.get(i));
            if (used > historyChars) {
                break;
            }
            if (messages.get(i).role() == AgentMessage.Role.USER) {
                start = i;
            }
        }
        return List.copyOf(new ArrayList<>(messages.subList(start, messages.size())));
    }

    private static int sizeOf(AgentMessage message) {
        int size = message.text().length();
        for (ToolCall call : message.toolCalls()) {
            size += call.name().length() + call.arguments().toString().length();
        }
        return size;
    }
}
