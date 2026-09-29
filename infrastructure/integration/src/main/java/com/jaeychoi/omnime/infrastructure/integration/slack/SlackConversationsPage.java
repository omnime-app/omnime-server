package com.jaeychoi.omnime.infrastructure.integration.slack;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Slack {@code users.conversations} 한 쪽. 문서: https://docs.slack.dev/reference/methods/users.conversations
 * — "List conversations the calling user is a member of." 다음 쪽은 {@code response_metadata.next_cursor}로
 * 이어지고, 비어 있으면 끝이다. 실패도 HTTP 200에 {@code ok=false}로 온다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record SlackConversationsPage(
        Boolean ok,
        String error,
        List<Conversation> channels,
        @JsonProperty("response_metadata") ResponseMetadata responseMetadata) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Conversation(String id) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ResponseMetadata(@JsonProperty("next_cursor") String nextCursor) {}

    boolean isFailure() {
        return !Boolean.TRUE.equals(ok);
    }

    boolean contains(String channelId) {
        return channels != null
                && channels.stream().anyMatch(channel -> channel != null && channelId.equals(channel.id()));
    }

    /** 다음 쪽을 여는 커서. 끝이면 비어 있다. */
    String nextCursor() {
        return responseMetadata == null || responseMetadata.nextCursor() == null ? "" : responseMetadata.nextCursor();
    }
}
